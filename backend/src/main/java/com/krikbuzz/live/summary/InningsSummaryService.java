package com.krikbuzz.live.summary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ai.GroqClient;
import com.krikbuzz.live.ball.Ball;
import com.krikbuzz.live.ball.BallRepository;
import com.krikbuzz.live.realtime.RealtimeFanout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class InningsSummaryService {
    private static final Logger log = LoggerFactory.getLogger(InningsSummaryService.class);
    private static final Pattern NUMBER = Pattern.compile("(?<![A-Za-z])\\d+(?:\\.\\d+)?");
    private final BallRepository balls;
    private final InningsSummaryRepository summaries;
    private final GroqClient groq;
    private final ObjectMapper mapper;
    private final RealtimeFanout fanout;
    private final TransactionTemplate transactions;

    public InningsSummaryService(BallRepository balls, InningsSummaryRepository summaries, GroqClient groq, ObjectMapper mapper, RealtimeFanout fanout, PlatformTransactionManager transactionManager) {
        this.balls = balls;
        this.summaries = summaries;
        this.groq = groq;
        this.mapper = mapper;
        this.fanout = fanout;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public void generateAsync(String matchId, int cycle, int innings) {
        CompletableFuture.runAsync(() -> {
            try { transactions.executeWithoutResult(status -> generateAndSave(matchId, cycle, innings)); }
            catch (RuntimeException exception) { log.error("Innings summary failed for {}/{}/{}", matchId, cycle, innings, exception); }
        });
    }

    @Transactional
    public void generateAndSave(String matchId, int cycle, int innings) {
        if (summaries.existsByMatchIdAndCycleAndInnings(matchId, cycle, innings)) return;
        List<Ball> deliveries = balls.findByMatchIdAndCycleAndInningsOrderBySeqAsc(matchId, cycle, innings);
        if (deliveries.isEmpty()) return;
        long runs = deliveries.stream().mapToLong(ball -> ball.getRunsBat() + ball.getExtraRuns()).sum();
        int wickets = (int) deliveries.stream().filter(Ball::isWicket).count();
        int legalBalls = (int) deliveries.stream().filter(Ball::isLegal).count();
        List<String> highlights = createHighlights(deliveries, innings, runs, wickets, legalBalls);
        try {
            InningsSummary saved = summaries.saveAndFlush(new InningsSummary(matchId, cycle, innings, runs, wickets, legalBalls, highlights));
            Map<String, Object> event = Map.of("type", "innings_summary", "summary", view(saved));
            if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { fanout.event(matchId, event); }
            });
        } catch (DataIntegrityViolationException exception) {
            log.info("Innings summary already stored for {}/{}/{}", matchId, cycle, innings);
        }
    }

    @Transactional(readOnly = true)
    public List<SummaryView> latest(String matchId) {
        return summaries.findTop4ByMatchIdOrderByCycleDescInningsDesc(matchId).stream().map(this::view).toList();
    }

    private List<String> createHighlights(List<Ball> deliveries, int innings, long runs, int wickets, int legalBalls) {
        Map<String, Batter> batterStats = new LinkedHashMap<>();
        Map<String, Integer> bowlerWickets = new LinkedHashMap<>();
        int fours = 0;
        int sixes = 0;
        for (Ball ball : deliveries) {
            batterStats.compute(ball.getBatter(), (name, old) -> new Batter(name, (old == null ? 0 : old.runs()) + ball.getRunsBat(), (old == null ? 0 : old.fours()) + (ball.getRunsBat() == 4 ? 1 : 0), (old == null ? 0 : old.sixes()) + (ball.getRunsBat() == 6 ? 1 : 0)));
            if (ball.isWicket()) bowlerWickets.merge(ball.getBowler(), 1, Integer::sum);
            if (ball.getRunsBat() == 4) fours++;
            if (ball.getRunsBat() == 6) sixes++;
        }
        Batter top = batterStats.values().stream().max(Comparator.comparingInt(Batter::runs).thenComparing(Batter::name, Comparator.reverseOrder())).orElse(new Batter("No batter", 0, 0, 0));
        Map.Entry<String, Integer> leadingBowler = bowlerWickets.entrySet().stream().max(Map.Entry.comparingByValue()).orElse(Map.entry("No wickets", 0));
        String overs = legalBalls / 6 + "." + legalBalls % 6;
        Map<String, Object> facts = Map.of("innings",  innings, "runs", runs, "wickets", wickets, "overs", overs, "topScorer", Map.of("name", top.name(), "runs", top.runs(), "fours", top.fours(), "sixes", top.sixes()), "leadingWicketTaker", Map.of("name", leadingBowler.getKey(), "wickets", leadingBowler.getValue()), "fours", fours, "sixes", sixes);
        if (groq.isConfigured()) {
            try {
                String result = groq.complete("Create exactly three concise cricket innings highlights from only the provided JSON facts. Return JSON with a highlights array of exactly three strings. Do not add a player, event, or number absent from the facts.", mapper.writeValueAsString(facts), 0.15, 260);
                JsonNode parsed = mapper.readTree(result.replaceAll("(?s)^```(?:json)?\\s*", "").replaceAll("\\s*```$", "").trim());
                JsonNode items = parsed.path("highlights");
                if (items.isArray() && items.size() == 3) {
                    List<String> candidate = new ArrayList<>();
                    for (JsonNode item : items) candidate.add(item.asText("").trim());
                    if (candidate.stream().allMatch(text -> !text.isBlank() && text.length() <= 500) && grounded(candidate, facts)) return candidate;
                }
            } catch (Exception exception) {
                log.warn("AI innings summary failed; using fact-based summary ({})", exception.getClass().getSimpleName());
            }
        }
        return List.of("Innings " + innings + " closed on " + runs + "/" + wickets + " from " + overs + " overs.", top.name() + " top-scored with " + top.runs() + " runs, including " + top.fours() + " fours and " + top.sixes() + " sixes.", "The innings included " + fours + " fours and " + sixes + " sixes; " + leadingBowler.getKey() + " took " + leadingBowler.getValue() + " wickets.");
    }

    private boolean grounded(List<String> texts, Object facts) {
        Set<String> known = new HashSet<>();
        collect(facts, known);
        for (String text : texts) {
            Matcher matcher = NUMBER.matcher(text);
            while (matcher.find()) if (!known.contains(matcher.group())) return false;
        }
        return true;
    }

    private void collect(Object value, Set<String> output) {
        if (value instanceof Number number) output.add(number.toString());
        else if (value instanceof Map<?, ?> map) map.values().forEach(item -> collect(item, output));
        else if (value instanceof Iterable<?> iterable) iterable.forEach(item -> collect(item, output));
        else if (value instanceof String text) {
            Matcher matcher = NUMBER.matcher(text);
            while (matcher.find()) output.add(matcher.group());
        }
    }

    private SummaryView view(InningsSummary summary) {
        return new SummaryView(summary.getId(), summary.getMatchId(), summary.getCycle(), summary.getInnings(), summary.getRuns(), summary.getWickets(), summary.getLegalBalls(), summary.getHighlights(), summary.getCreatedAt());
    }

    private record Batter(String name, int runs, int fours, int sixes) {
    }

    public record SummaryView(Long id, String matchId, int cycle, int innings, long runs, int wickets, int legalBalls, List<String> highlights, java.time.Instant createdAt) {
    }
}
