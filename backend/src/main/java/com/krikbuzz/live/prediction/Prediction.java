package com.krikbuzz.live.prediction;
import jakarta.persistence.*;
import java.time.Instant;
@Entity @Table(name="predictions",uniqueConstraints=@UniqueConstraint(name="uq_prediction_user_over",columnNames={"user_id","match_id","cycle","innings","over_no"}))
public class Prediction {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @Column(name="user_id",nullable=false) private Long userId;
    @Column(name="match_id",nullable=false,length=64) private String matchId;
    @Column(nullable=false) private Integer cycle;
    @Column(nullable=false) private Integer innings;
    @Column(name="over_no",nullable=false) private Integer overNo;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=16) private PredictionBucket bucket;
    private Integer points;
    @Column(nullable=false) private Boolean scored=false;
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
    protected Prediction(){}
    public Prediction(Long userId,String matchId,int cycle,int innings,int overNo,PredictionBucket bucket){this.userId=userId;this.matchId=matchId;this.cycle=cycle;this.innings=innings;this.overNo=overNo;this.bucket=bucket;}
    @PrePersist void created(){if(createdAt==null)createdAt=Instant.now();}
    public Long getId(){return id;} public Long getUserId(){return userId;} public String getMatchId(){return matchId;}
    public Integer getCycle(){return cycle;} public Integer getInnings(){return innings;} public Integer getOverNo(){return overNo;}
    public PredictionBucket getBucket(){return bucket;} public Integer getPoints(){return points;} public Boolean isScored(){return scored;}
    public Instant getCreatedAt(){return createdAt;} public void score(int value){if(!Boolean.TRUE.equals(scored)){points=value;scored=true;}}
}
