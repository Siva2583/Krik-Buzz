package com.krikbuzz.live.summary;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.List;

@Entity
@Table(name = "innings_summaries", uniqueConstraints = @UniqueConstraint(name = "uq_innings_summary", columnNames = {"match_id", "cycle", "innings"}))
public class InningsSummary {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "match_id", nullable = false, length = 64)
    private String matchId;
    @Column(nullable = false)
    private int cycle;
    @Column(nullable = false)
    private int innings;
    @Column(nullable = false)
    private long runs;
    @Column(nullable = false)
    private int wickets;
    @Column(name = "legal_balls", nullable = false)
    private int legalBalls;
    @Column(name = "highlight_one", nullable = false, length = 500)
    private String highlightOne;
    @Column(name = "highlight_two", nullable = false, length = 500)
    private String highlightTwo;
    @Column(name = "highlight_three", nullable = false, length = 500)
    private String highlightThree;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected InningsSummary() {
    }

    public InningsSummary(String matchId, int cycle, int innings, long runs, int wickets, int legalBalls, List<String> highlights) {
        this.matchId = matchId;
        this.cycle = cycle;
        this.innings = innings;
        this.runs = runs;
        this.wickets = wickets;
        this.legalBalls = legalBalls;
        this.highlightOne = highlights.get(0);
        this.highlightTwo = highlights.get(1);
        this.highlightThree = highlights.get(2);
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getMatchId() { return matchId; }
    public int getCycle() { return cycle; }
    public int getInnings() { return innings; }
    public long getRuns() { return runs; }
    public int getWickets() { return wickets; }
    public int getLegalBalls() { return legalBalls; }
    public String getHighlightOne() { return highlightOne; }
    public String getHighlightTwo() { return highlightTwo; }
    public String getHighlightThree() { return highlightThree; }
    public Instant getCreatedAt() { return createdAt; }
    public List<String> getHighlights() { return List.of(highlightOne, highlightTwo, highlightThree); }
}
