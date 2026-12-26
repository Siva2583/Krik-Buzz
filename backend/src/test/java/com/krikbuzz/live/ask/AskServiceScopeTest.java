package com.krikbuzz.live.ask;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.krikbuzz.live.ai.GroqClient;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class AskServiceScopeTest {
 @Test void rejectsWinnerPredictionBeforeDatabaseOrLlmWork(){
  JdbcTemplate jdbc=mock(JdbcTemplate.class);GroqClient groq=mock(GroqClient.class);AskService service=new AskService(jdbc,groq,new ObjectMapper());
  var answer=service.ask("demo","Who will win?");assertFalse(answer.grounded());assertTrue(answer.answer().contains("can't answer"));verifyNoInteractions(jdbc,groq);
 }
 @Test void rejectsUnsupportedSpecificPlayerQueryBeforeDatabaseOrLlm(){
  JdbcTemplate jdbc=mock(JdbcTemplate.class);GroqClient groq=mock(GroqClient.class);AskService service=new AskService(jdbc,groq,new ObjectMapper());
  var answer=service.ask("demo","How many runs did Kohli score?");assertFalse(answer.grounded());verifyNoInteractions(jdbc,groq);
 }
}
