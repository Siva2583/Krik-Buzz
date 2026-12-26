package com.krikbuzz.live.ask;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ai.GroqClient;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.Map;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
class AskServiceGroundingTest {
 @Test void allowsFactsNumberAndRefusesInventedNumber(){
  AskService service=new AskService(mock(JdbcTemplate.class),mock(GroqClient.class),new ObjectMapper());
  Object facts=Map.of("totalRuns",7,"runRate",3.5,"innings",List.of(Map.of("wickets",2)));
  assertTrue(service.numbersGrounded("The score is 7 and run rate is 3.50.",facts));
  assertFalse(service.numbersGrounded("The score is 8.",facts));
 }
}
