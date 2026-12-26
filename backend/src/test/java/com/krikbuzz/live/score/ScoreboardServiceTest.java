package com.krikbuzz.live.score;
import com.krikbuzz.live.ball.Ball;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ScoreboardServiceTest {
    @Test void countsLegalOversNotDeliveriesAndIncludesExtrasInRunRate(){
        List<Ball> balls=List.of(
          new Ball("demo",1,1,1,0,1,"A","B",4,null,0,true,false,null),
          new Ball("demo",2,1,1,0,1,"A","B",0,"WIDE",1,false,false,null),
          new Ball("demo",3,1,1,0,2,"A","B",0,"BYE",1,true,false,null),
          new Ball("demo",4,1,1,0,3,"A","B",6,null,0,true,true,"BOWLED"),
          new Ball("demo",5,1,1,0,4,"A","B",1,null,0,true,false,null),
          new Ball("demo",6,1,1,0,5,"A","B",0,null,0,true,false,null),
          new Ball("demo",7,1,1,0,6,"A","B",2,null,0,true,false,null));
        var score=ScoreboardService.calculate("demo",balls);
        assertEquals(15,score.runs());assertEquals(1,score.wickets());assertEquals("1.0",score.overs());
        assertEquals(15.0,score.runRate(),0.0001);assertEquals(1,score.innings().get(0).fours());assertEquals(1,score.innings().get(0).sixes());
    }
    @Test void scoreResetsForTheLatestDemoCycle(){
        List<Ball> balls=List.of(
          new Ball("demo",1,1,1,0,1,"A","B",6,null,0,true,false,null),
          new Ball("demo",2,2,1,0,1,"C","D",1,null,0,true,false,null));
        var score=ScoreboardService.calculate("demo",balls);
        assertEquals(1,score.runs());assertEquals("0.1",score.overs());assertEquals(1,score.innings().size());assertEquals(1,score.innings().get(0).runs());
    }
    @Test void emptyScoreIsSafe(){var score=ScoreboardService.calculate("demo",List.of());assertEquals("0.0",score.overs());assertEquals(0.0,score.runRate());}
}
