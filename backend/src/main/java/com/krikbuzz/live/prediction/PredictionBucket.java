package com.krikbuzz.live.prediction;
public enum PredictionBucket {
    ZERO_TO_FIVE("0-5"), SIX_TO_TEN("6-10"), ELEVEN_PLUS("11+");
    private final String wire;
    PredictionBucket(String wire){this.wire=wire;}
    public String wire(){return wire;}
    public int scoreAgainst(int runs){
        PredictionBucket actual=forRuns(runs);
        if(this==actual)return 10;
        return Math.abs(this.ordinal()-actual.ordinal())==1?3:0;
    }
    public static PredictionBucket forRuns(int runs){if(runs<=5)return ZERO_TO_FIVE;if(runs<=10)return SIX_TO_TEN;return ELEVEN_PLUS;}
    public static PredictionBucket parse(String text){for(var b:values())if(b.wire.equals(text))return b;throw new IllegalArgumentException("Bucket must be 0-5, 6-10, or 11+");}
}
