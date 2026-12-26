package com.krikbuzz.live.prediction;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class PredictionBucketTest {
 @Test void bucketBoundariesAreExact(){assertEquals(PredictionBucket.ZERO_TO_FIVE,PredictionBucket.forRuns(5));assertEquals(PredictionBucket.SIX_TO_TEN,PredictionBucket.forRuns(6));assertEquals(PredictionBucket.SIX_TO_TEN,PredictionBucket.forRuns(10));assertEquals(PredictionBucket.ELEVEN_PLUS,PredictionBucket.forRuns(11));}
 @Test void exactAdjacentAndNonAdjacentScoring(){assertEquals(10,PredictionBucket.SIX_TO_TEN.scoreAgainst(8));assertEquals(3,PredictionBucket.ZERO_TO_FIVE.scoreAgainst(8));assertEquals(0,PredictionBucket.ZERO_TO_FIVE.scoreAgainst(14));}
 @Test void apiBucketLabelsParseOnlySupportedValues(){assertEquals(PredictionBucket.ELEVEN_PLUS,PredictionBucket.parse("11+"));assertThrows(IllegalArgumentException.class,()->PredictionBucket.parse("6-11"));}
}
