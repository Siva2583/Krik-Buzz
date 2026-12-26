package com.krikbuzz.live.ball;
import jakarta.persistence.*;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

@Entity
@Table(name = "balls", uniqueConstraints = @UniqueConstraint(name = "uq_balls_match_seq", columnNames = {"match_id", "seq"}))
public class Ball {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name="match_id", nullable=false, length=64) private String matchId;
    @Column(nullable=false) private Long seq;
    @Column(nullable=false) private Integer cycle;
    @Column(nullable=false) private Integer innings;
    @Column(name="over_no", nullable=false) private Integer overNo;
    @Column(name="legal_ball_no", nullable=false) private Integer legalBallNo;
    @Column(nullable=false, length=100) private String batter;
    @Column(nullable=false, length=100) private String bowler;
    @Column(name="runs_bat", nullable=false) private Integer runsBat;
    @Column(name="extra_type", length=20) private String extraType;
    @Column(name="extra_runs", nullable=false) private Integer extraRuns;
    @Column(name="is_legal", nullable=false) private Boolean legal;
    @Column(name="is_wicket", nullable=false) private Boolean wicket;
    @Column(name="wicket_type", length=30) private String wicketType;
    @Column(length=500) private String commentary;
    @Column(name="created_at", nullable=false, updatable=false) private Instant createdAt;
    protected Ball() {}
    public Ball(String matchId,long seq,int cycle,int innings,int overNo,int legalBallNo,String batter,String bowler,
                int runsBat,String extraType,int extraRuns,boolean legal,boolean wicket,String wicketType) {
        this.matchId=matchId;this.seq=seq;this.cycle=cycle;this.innings=innings;this.overNo=overNo;
        this.legalBallNo=legalBallNo;this.batter=batter;this.bowler=bowler;this.runsBat=runsBat;
        this.extraType=extraType;this.extraRuns=extraRuns;this.legal=legal;this.wicket=wicket;this.wicketType=wicketType;
    }
    @PrePersist void created(){if(createdAt==null)createdAt=Instant.now();}
    public Long getId(){return id;} public String getMatchId(){return matchId;} public Long getSeq(){return seq;}
    public Integer getCycle(){return cycle;} public Integer getInnings(){return innings;} public Integer getOverNo(){return overNo;}
    public Integer getLegalBallNo(){return legalBallNo;} public String getBatter(){return batter;} public String getBowler(){return bowler;}
    public Integer getRunsBat(){return runsBat;} public String getExtraType(){return extraType;} public Integer getExtraRuns(){return extraRuns;}
    @JsonProperty("isLegal") public Boolean isLegal(){return legal;} @JsonProperty("isWicket") public Boolean isWicket(){return wicket;} public String getWicketType(){return wicketType;}
    public String getCommentary(){return commentary;} public void setCommentary(String commentary){this.commentary=commentary;} public Instant getCreatedAt(){return createdAt;}
}
