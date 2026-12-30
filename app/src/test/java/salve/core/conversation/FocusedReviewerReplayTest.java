package salve.core.conversation;
import org.junit.Test;
import static org.junit.Assert.*;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** Frozen synthetic E2B outputs; rubric was scored before conditions were unblinded. Not a model or mobile test. */
public class FocusedReviewerReplayTest {
 @Test public void actualOutputDetectionDoesNotMistakeAValidChoiceForDeflection() throws Exception {
  InputStream stream=getClass().getResourceAsStream("/focused_reviewer_replay_807.json");assertNotNull(stream);
  JsonArray rows;try(InputStream in=stream;Reader reader=new InputStreamReader(in,StandardCharsets.UTF_8)){rows=JsonParser.parseReader(reader).getAsJsonArray();}
  int passed=0,passedFlags=0,failed=0,failedFlags=0,partial=0,partialFlags=0,invalid=0;
  for(JsonElement e:rows){JsonObject x=e.getAsJsonObject();if(!x.get("valid").getAsBoolean()){invalid++;continue;}
   String q=x.get("input").getAsString(),answer=x.get("answer").getAsString(),p=x.get("prevUser").getAsString(),a=x.get("prevAssistant").getAsString();
   DialogueFocus.State s=new DialogueFocus.State();DialogueFocus.observeUser(s,p,100);DialogueFocus.observeUser(s,q,200);
   DialogueFocus.Reading reading=DialogueFocus.read(s,q,a,200);
   ReplyReviewer.Review review=ReplyReviewer.review(answer,q,Collections.singletonList(a),reading,true,TurnChecks.problem(q,answer,false));
   boolean flag=review.needsRewrite();switch(x.get("score").getAsString()){
    case "P":passed++;if(flag)passedFlags++;break;
    case "F":failed++;if(flag)failedFlags++;break;
    case "M":partial++;if(flag)partialFlags++;break;
    default:fail("unknown rubric");
   }
  }
  assertEquals(23,passed);assertEquals(4,failed);assertEquals(12,partial);assertEquals(3,invalid);
  // Baseline was 6/23 false flags and 2/4 detected failures. Do not worsen known detection.
  assertTrue(passedFlags<=1);assertTrue(failedFlags>=3);assertEquals(1,partialFlags);
 }
}
