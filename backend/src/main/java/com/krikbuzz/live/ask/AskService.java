package com.krikbuzz.live.ask;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ai.GroqClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AskService {
    private static final Logger log = LoggerFactory.getLogger(AskService.class);
    private static final String REFUSAL = "I can't answer that from the available match facts.";
    private static final Pattern NUMBER = Pattern.compile("(?<![A-Za-z])\\d+(?:\\.\\d+)?");
    private static final Pattern BATTER_RUNS = Pattern.compile("how many runs (?:did|has) ([a-z][a-z .'-]*?)(?: score| scored| make| made)");
    private static final Pattern BOWLER_WICKETS = Pattern.compile("how many wickets (?:did|has) ([a-z][a-z .'-]*?)(?: take| taken| get| got)");

    private final JdbcTemplate jdbc;
    private final GroqClient groq;
    private final ObjectMapper mapper;

    public AskService(JdbcTemplate jdbc, GroqClient groq, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.groq = groq;
        this.mapper = mapper;
    }

    public Answer ask(String matchId, String rawQuestion) {
        String question = rawQuestion == null ? "" : rawQuestion.trim();
        if (question.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Question cannot be empty");
        if (question.length() > 300) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Question must be at most 300 characters");
        if (!isPotentiallyInScope(question)) return new Answer(REFUSAL, false);

        Map<String, Object> facts = loadFacts(matchId);
        if (!playerQuestionIsBackedByFacts(question, facts)) return new Answer(REFUSAL, false);
        if (!groq.isConfigured()) {
            log.warn("Ask fallback for match {}: GROQ_API_KEY is not visible to the Spring Boot process", matchId);
            return new Answer(REFUSAL, false);
        }

        try {
            String factsJson = mapper.writeValueAsString(facts);
            String raw = groq.complete(
                    "You answer cricket questions using only the supplied JSON facts. Do not guess, infer unavailable stats, or answer about other matches. If facts do not contain the answer, return a safe refusal. For current-player questions, describe the batter and bowler on the most recent recorded delivery and state that striker/non-striker is not tracked. Return exactly JSON with one string field named answer. Express numeric quantities using digits, not number words.",
                    "MATCH FACTS JSON: " + factsJson + "\nQUESTION: " + question,
                    0.1,
                    512
            );
            JsonNode result = mapper.readTree(stripFences(raw));
            String answer = result.path("answer").asText("").trim();
            if (answer.isBlank()) {
                log.warn("Ask fallback for match {}: Groq response had no answer field", matchId);
                return new Answer(REFUSAL, false);
            }
            if (!numbersGrounded(answer, facts)) {
                log.warn("Ask fallback for match {}: answer failed numeric facts check", matchId);
                return new Answer(REFUSAL, false);
            }
            return new Answer(answer, true);
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) Thread.currentThread().interrupt();
            log.error("Ask fallback for match {} after Groq/JSON error ({}): {}", matchId,
                    ex.getClass().getSimpleName(), ex.getMessage());
            return new Answer(REFUSAL, false);
        }
    }

    /** Fast pre-filter: out-of-scope intent is rejected before SQL facts or any model call. */
    private boolean knownPlayer(String requested, List<String> roster) {
        String normalized = normalizeName(requested);
        return roster.stream().anyMatch(player -> normalizeName(player).equals(normalized));
    }

    private boolean isPotentiallyInScope(String raw) {
        String q = raw.toLowerCase(Locale.ROOT);
        if (q.matches(".*\\b(who will win|who wins|winner|predict|prediction|opinion|think|should|likely to win|last match|next match|other match|versus|vs)\\b.*")) return false;
        if (List.of("new zealand", "pakistan", "south africa", "england", "sri lanka", "bangladesh", "afghanistan", "west indies", "ireland")
                .stream().anyMatch(q::contains)) return false;
        boolean batterRuns = BATTER_RUNS.matcher(q).find();
        boolean bowlerWickets = BOWLER_WICKETS.matcher(q).find();
        if (batterRuns && !knownPlayer(BATTER_RUNS.matcher(q).replaceAll("$1"), List.of("Rohit Sharma", "Virat Kohli", "Shubman Gill", "Suryakumar Yadav"))) return false;
        if (bowlerWickets && !knownPlayer(BOWLER_WICKETS.matcher(q).replaceAll("$1"), List.of("Pat Cummins", "Mitchell Starc", "Josh Hazlewood"))) return false;
        boolean topScorer = q.contains("top scorer") || q.contains("highest scorer") || q.contains("most runs") || q.contains("leading scorer");
        boolean bestBowler = q.contains("best bowler") || q.contains("most wickets") || q.contains("leading wicket taker") || q.contains("leading wicket-taker");
        boolean score = q.contains("score") || q.contains("total runs") || q.contains("how many runs") || q.contains("match runs") || q.contains("current runs");
        boolean wickets = q.contains("wickets") || q.contains("wicket total");
        boolean ratesAndExtras = q.contains("run rate") || q.contains("required rate") || q.contains("extras") || q.contains("how many fours")
                || q.contains("number of fours") || q.contains("how many sixes") || q.contains("number of sixes")
                || q.contains("boundaries") || q.contains("fours") || q.contains("sixes");
        boolean innings = q.contains("innings") || q.contains("inning");
        boolean over = q.contains("over") || q.contains("overs") || q.contains("balls left") || q.contains("balls in this over");
        boolean delivery = q.contains("last ball") || q.contains("last delivery") || q.contains("what just happened");
        boolean currentPlayers = q.contains("current player") || q.contains("who is batting")
                || q.contains("who is bowling") || q.contains("who is at the crease")
                || q.contains("who faced the last ball");
        return batterRuns || bowlerWickets || topScorer || bestBowler || score || wickets || ratesAndExtras || innings || over || delivery || currentPlayers;
    }

    private boolean playerQuestionIsBackedByFacts(String raw, Map<String, Object> facts) {
        String q = raw.toLowerCase(Locale.ROOT);
        Matcher batter = BATTER_RUNS.matcher(q);
        if (batter.find()) return containsPlayer(facts.get("batters"), batter.group(1));
        Matcher bowler = BOWLER_WICKETS.matcher(q);
        if (bowler.find()) return containsPlayer(facts.get("bowlers"), bowler.group(1));
        if (q.contains("current player") || q.contains("who is batting") || q.contains("who is bowling")
                || q.contains("who is at the crease") || q.contains("who faced the last ball")) {
            Object last = facts.get("lastBall");
            return last instanceof Map<?, ?> map && map.containsKey("batter") && map.containsKey("bowler");
        }
        return true;
    }

    private boolean containsPlayer(Object rows, String requested) {
        if (!(rows instanceof List<?> list)) return false;
        String name = normalizeName(requested);
        for (Object row : list) {
            if (row instanceof Map<?, ?> map && normalizeName(String.valueOf(map.get("name"))).equals(name)) return true;
        }
        return false;
    }

    private String normalizeName(String value) {
        return value.toLowerCase(Locale.ROOT).replaceAll("[^a-z ]", " ").replaceAll("\\s+", " ").trim();
    }

    private Map<String, Object> loadFacts(String matchId) {
        Integer activeCycle = jdbc.queryForObject("SELECT COALESCE(MAX(cycle),1) FROM balls WHERE match_id=?", Integer.class, matchId);
        Map<String, Object> totals = jdbc.queryForMap("""
                SELECT COALESCE(SUM(runs_bat + extra_runs),0)::bigint AS total_runs,
                  COUNT(*) FILTER (WHERE is_wicket)::bigint AS wickets,
                  COUNT(*) FILTER (WHERE is_legal)::bigint AS legal_balls,
                  COUNT(*) FILTER (WHERE runs_bat=4)::bigint AS fours,
                  COUNT(*) FILTER (WHERE runs_bat=6)::bigint AS sixes,
                  COALESCE(SUM(extra_runs),0)::bigint AS extras,
                  COALESCE(ROUND(SUM(runs_bat + extra_runs)::numeric * 6 / NULLIF(COUNT(*) FILTER (WHERE is_legal),0),2),0) AS run_rate
                FROM balls WHERE match_id=? AND cycle=?
                """, matchId, activeCycle);
        Map<String, Object> topScorer = firstOrEmpty(jdbc.queryForList(
                "SELECT batter AS name, COALESCE(SUM(runs_bat),0)::bigint AS runs FROM balls WHERE match_id=? AND cycle=? GROUP BY batter ORDER BY runs DESC,batter ASC LIMIT 1", matchId, activeCycle));
        Map<String, Object> bestBowler = firstOrEmpty(jdbc.queryForList(
                "SELECT bowler AS name, COUNT(*) FILTER (WHERE is_wicket)::bigint AS wickets FROM balls WHERE match_id=? AND cycle=? GROUP BY bowler ORDER BY wickets DESC,bowler ASC LIMIT 1", matchId, activeCycle));
        List<Map<String, Object>> batters = jdbc.queryForList(
                "SELECT batter AS name, COALESCE(SUM(runs_bat),0)::bigint AS runs, COUNT(*) FILTER (WHERE runs_bat=4)::bigint AS fours, COUNT(*) FILTER (WHERE runs_bat=6)::bigint AS sixes FROM balls WHERE match_id=? AND cycle=? GROUP BY batter ORDER BY runs DESC,batter ASC", matchId, activeCycle);
        List<Map<String, Object>> bowlers = jdbc.queryForList(
                "SELECT bowler AS name, COUNT(*) FILTER (WHERE is_wicket)::bigint AS wickets FROM balls WHERE match_id=? AND cycle=? GROUP BY bowler ORDER BY wickets DESC,bowler ASC", matchId, activeCycle);
        List<Map<String, Object>> inningsTotals = jdbc.queryForList(
                "SELECT cycle,innings,COALESCE(SUM(runs_bat+extra_runs),0)::bigint AS runs,COUNT(*) FILTER (WHERE is_wicket)::bigint AS wickets,COUNT(*) FILTER (WHERE is_legal)::bigint AS legal_balls FROM balls WHERE match_id=? AND cycle=? GROUP BY cycle,innings ORDER BY cycle,innings", matchId, activeCycle);
        Map<String, Object> latest = firstOrEmpty(jdbc.queryForList(
                "SELECT seq,cycle,innings,over_no,legal_ball_no,batter,bowler,runs_bat,extra_type,extra_runs,is_legal,is_wicket,wicket_type FROM balls WHERE match_id=? AND cycle=? ORDER BY seq DESC LIMIT 1", matchId, activeCycle));

        Map<String, Object> current = currentState(matchId, latest);
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("topScorer", topScorer);
        facts.put("bestBowler", bestBowler);
        facts.put("batters", batters);
        facts.put("bowlers", bowlers);
        facts.put("matchTotals", totals);
        facts.put("inningsTotals", inningsTotals);
        facts.put("current", current);
        facts.put("lastBall", latest);
        Map<String, Object> currentPlayers = new LinkedHashMap<>();
        if (!latest.isEmpty()) {
            currentPlayers.put("batterOnMostRecentDelivery", latest.get("batter"));
            currentPlayers.put("bowlerOnMostRecentDelivery", latest.get("bowler"));
            currentPlayers.put("limitation", "Striker and non-striker are not separately tracked by this demo simulator.");
        }
        facts.put("currentPlayers", currentPlayers);
        return facts;
    }

    private Map<String, Object> currentState(String matchId, Map<String, Object> latest) {
        int cycle = 1;
        int innings = 1;
        int overNo = 0;
        if (!latest.isEmpty()) {
            cycle = number(latest.get("cycle"));
            innings = number(latest.get("innings"));
            int priorOver = number(latest.get("over_no"));
            int priorLegalBall = number(latest.get("legal_ball_no"));
            Map<String, Object> inningCounts = jdbc.queryForMap(
                    "SELECT COUNT(*) FILTER (WHERE is_legal)::bigint AS legal_balls, COUNT(*) FILTER (WHERE is_wicket)::bigint AS wickets FROM balls WHERE match_id=? AND cycle=? AND innings=?",
                    matchId, cycle, innings);
            boolean ended = number(inningCounts.get("legal_balls")) >= 120 || number(inningCounts.get("wickets")) >= 10;
            if (ended) {
                if (innings == 1) innings = 2;
                else { cycle++; innings = 1; }
                overNo = 0;
            } else {
                overNo = priorOver + (priorLegalBall >= 6 ? 1 : 0);
                if (overNo >= 20) {
                    if (innings == 1) innings = 2;
                    else { cycle++; innings = 1; }
                    overNo = 0;
                }
            }
        }
        Map<String, Object> overStats = jdbc.queryForMap(
                "SELECT COALESCE(SUM(runs_bat+extra_runs),0)::bigint AS runs, COUNT(*) FILTER (WHERE is_legal)::bigint AS legal_balls FROM balls WHERE match_id=? AND cycle=? AND innings=? AND over_no=?",
                matchId, cycle, innings, overNo);
        Map<String, Object> currentInnings = jdbc.queryForMap(
                "SELECT COALESCE(SUM(runs_bat+extra_runs),0)::bigint AS runs, COUNT(*) FILTER (WHERE is_wicket)::bigint AS wickets, COUNT(*) FILTER (WHERE is_legal)::bigint AS legal_balls, COALESCE(ROUND(SUM(runs_bat+extra_runs)::numeric*6/NULLIF(COUNT(*) FILTER (WHERE is_legal),0),2),0) AS run_rate FROM balls WHERE match_id=? AND cycle=? AND innings=?",
                matchId, cycle, innings);
        int legalInOver = number(overStats.get("legal_balls"));
        Map<String, Object> current = new LinkedHashMap<>();
        current.put("cycle", cycle);
        current.put("innings", innings);
        current.put("overNumber", overNo + 1);
        current.put("legalBallsInOver", legalInOver);
        current.put("legalBallsRemainingInOver", Math.max(0, 6 - legalInOver));
        current.put("runsInOver", number(overStats.get("runs")));
        current.put("runs", number(currentInnings.get("runs")));
        current.put("wickets", number(currentInnings.get("wickets")));
        current.put("legalBalls", number(currentInnings.get("legal_balls")));
        current.put("overs", number(currentInnings.get("legal_balls")) / 6 + "." + number(currentInnings.get("legal_balls")) % 6);
        current.put("runRate", currentInnings.get("run_rate"));
        return current;
    }

    private int number(Object value) { return value instanceof Number n ? n.intValue() : 0; }
    private Map<String, Object> firstOrEmpty(List<Map<String, Object>> list) { return list.isEmpty() ? Map.of() : list.get(0); }

    boolean numbersGrounded(String answer, Object facts) {
        Set<String> allowed = new HashSet<>();
        collectNumbers(facts, allowed);
        Matcher matcher = NUMBER.matcher(answer);
        while (matcher.find()) if (!allowed.contains(normalNumber(matcher.group()))) return false;
        return true;
    }

    private void collectNumbers(Object value, Set<String> output) {
        if (value instanceof Number number) output.add(normalNumber(number.toString()));
        else if (value instanceof Map<?, ?> map) map.values().forEach(item -> collectNumbers(item, output));
        else if (value instanceof Iterable<?> iterable) iterable.forEach(item -> collectNumbers(item, output));
        else if (value instanceof String string) {
            Matcher matcher = NUMBER.matcher(string);
            while (matcher.find()) output.add(normalNumber(matcher.group()));
        }
    }

    private String normalNumber(String value) {
        try { return new BigDecimal(value).stripTrailingZeros().toPlainString(); }
        catch (NumberFormatException ex) { return value; }
    }

    private String stripFences(String value) {
        return value.replaceAll("(?s)^```(?:json)?\\s*", "").replaceAll("\\s*```$", "").trim();
    }

    public record Answer(String answer, boolean grounded) { }
}
