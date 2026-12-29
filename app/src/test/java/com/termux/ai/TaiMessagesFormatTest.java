package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** Anthropic's Messages format against the OpenAI shape the rest of the app keeps. */
public class TaiMessagesFormatTest {
    private static final String TOOLS = "[{'type':'function','function':{'name':'run','description':'Runs it',"
        + "'parameters':{'type':'object','properties':{'command':{'type':'string'}}}}},"
        + "{'type':'function','function':{'name':'ping'}}]";
    private static final String TWO_CALLS = "{'role':'assistant','content':'Let me look.','tool_calls':["
        + "{'id':'call.1','type':'function','function':{'name':'run','arguments':'{\\'command\\':\\'ls\\'}'}},"
        + "{'id':'call.2','type':'function','function':{'name':'ping','arguments':''}}]}";

    // ---------------------------------------------------------------- request

    @Test
    public void aRoundOfCallsGoesOutAsOneTurnEach() throws Exception {
        JSONObject body = request("{'model':'m','stream':true,'temperature':0.2,'top_p':1,'stream_options':{'include_usage':true},"
            + "'tools':" + TOOLS + ",'messages':[{'role':'system','content':'Be brief.'},{'role':'user','content':'Look'},"
            + TWO_CALLS + ",{'role':'tool','tool_call_id':'call.1','content':'a.txt'},"
            + "{'role':'tool','tool_call_id':'call.2','content':''},{'role':'user','content':'Go on'}]}");

        assertEquals("Be brief.", body.getJSONArray("system").getJSONObject(0).getString("text"));
        for (String key : new String[] {"temperature", "top_p", "stream_options"}) assertFalse(key, body.has(key));
        assertTrue(body.getBoolean("stream"));
        JSONArray messages = body.getJSONArray("messages");
        assertEquals("user:text assistant:text,tool_use,tool_use user:tool_result,tool_result,text", outline(messages));
        JSONArray calls = messages.getJSONObject(1).getJSONArray("content");
        assertEquals("ls", calls.getJSONObject(1).getJSONObject("input").getString("command"));
        assertEquals(0, calls.getJSONObject(2).getJSONObject("input").length());
        JSONArray results = messages.getJSONObject(2).getJSONArray("content");
        assertEquals("call_1", calls.getJSONObject(1).getString("id"));
        assertEquals("call_1", results.getJSONObject(0).getString("tool_use_id"));
        assertEquals("a.txt", results.getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"));
        assertFalse("blank text is refused", results.getJSONObject(1).has("content"));
        JSONArray tools = body.getJSONArray("tools");
        assertEquals("Runs it", tools.getJSONObject(0).getString("description"));
        assertTrue(tools.getJSONObject(0).getJSONObject("input_schema").getJSONObject("properties").has("command"));
        assertEquals("object", tools.getJSONObject(1).getJSONObject("input_schema").getString("type"));
    }

    @Test
    public void aCallWithoutAResultSaysItWasNotRun() throws Exception {
        JSONArray messages = request("{'model':'m','tools':" + TOOLS + ",'messages':[{'role':'user','content':'Look'},"
            + TWO_CALLS + ",{'role':'tool','tool_call_id':'call.2','content':'pong'},{'role':'user','content':'Stop'}]}")
            .getJSONArray("messages");
        assertEquals("user:text assistant:text,tool_use,tool_use user:tool_result,tool_result,text", outline(messages));
        JSONObject missing = messages.getJSONObject(2).getJSONArray("content").getJSONObject(1);
        assertEquals("call_1", missing.getString("tool_use_id"));
        assertTrue(missing.getBoolean("is_error"));
    }

    /** The Assistant asks again without tools when a model refuses them, with the work done so far in the history. */
    @Test
    public void withoutToolsTheCallsAreToldAsText() throws Exception {
        JSONObject body = request("{'model':'m','messages':[{'role':'user','content':'Look'}," + TWO_CALLS
            + ",{'role':'tool','tool_call_id':'call.1','content':'a.txt'}]}");
        assertEquals("user:text assistant:text,text,text user:text", outline(body.getJSONArray("messages")));
        assertFalse(body.has("tools"));
        assertTrue(body.toString().contains("ls"));
        assertTrue(body.toString().contains("a.txt"));
    }

    /** The server signs a thought for the conversation it came from and refuses it changed: it goes back as it came. */
    @Test
    public void aThoughtGoesBackSignedAndFirstInItsTurn() throws Exception {
        String kept = "{'role':'assistant','content':'','reasoning_details':[{'type':'reasoning.text','text':'Hm.','signature':'x','index':0},"
            + "{'type':'reasoning.encrypted','data':'D','index':1},{'type':'reasoning.text','text':'Nobody signed this.'}],'tool_calls':["
            + "{'id':'c1','type':'function','function':{'name':'ping','arguments':''}}]},{'role':'tool','tool_call_id':'c1','content':'pong'}]}";
        JSONObject body = request("{'model':'m','reasoning_effort':'high','tools':" + TOOLS + ",'messages':[{'role':'user','content':'Look'}," + kept);
        assertEquals("user:text assistant:thinking,redacted_thinking,tool_use user:tool_result", outline(body.getJSONArray("messages")));
        JSONArray turn = body.getJSONArray("messages").getJSONObject(1).getJSONArray("content");
        assertEquals("Hm. x", turn.getJSONObject(0).getString("thinking") + " " + turn.getJSONObject(0).getString("signature"));
        assertEquals("D", turn.getJSONObject(1).getString("data"));
        assertEquals("high", body.getJSONObject("output_config").getString("effort"));
        assertTrue(TaiMessagesFormat.bindsThoughts(body.toString()));

        JSONObject plain = request("{'model':'m','messages':[{'role':'user','content':'What is \\'block_binding\\': ?'}," + kept);
        assertFalse("without tools no thought is sent", plain.toString().contains("Hm."));
        assertFalse(TaiMessagesFormat.bindsThoughts(plain.toString()));
    }

    /** Claude before 4.6 takes neither; each is refused by itself. */
    @Test
    public void aModelThatTakesNoThinkingIsAskedWithout() throws Exception {
        JSONObject body = request("{'model':'m','reasoning_effort':'high','tools':" + TOOLS + ",'messages':[{'role':'user','content':'Look'},"
            + "{'role':'assistant','content':'Done.','reasoning_details':[{'type':'reasoning.text','text':'Hm.','signature':'x'}]},"
            + "{'role':'user','content':'Again'}]}");
        JSONObject calm = TaiMessagesFormat.retryBody(body, 400, "{'error':{'message':'This model does not support the effort parameter.'}}");
        assertFalse(calm.has("output_config"));
        assertTrue(calm.has("thinking"));
        JSONObject bare = TaiMessagesFormat.retryBody(calm, 400, "{'error':{'message':'adaptive thinking is not supported on this model'}}");
        assertFalse(bare.has("thinking"));
        assertEquals("user:text assistant:text user:text", outline(bare.getJSONArray("messages")));
        assertNull("nothing left to leave out", TaiMessagesFormat.retryBody(bare, 400, "{'error':{'message':'thinking'}}"));
    }

    @Test
    public void aPictureGoesAsItsBytesOrItsAddress() throws Exception {
        JSONArray content = request("{'model':'m','messages':[{'role':'user','content':[{'type':'text','text':'What is it?'},"
            + "{'type':'image_url','image_url':{'url':'data:image/png;base64,AAAA'}},"
            + "{'type':'image_url','image_url':{'url':'https://x.example/a.png'}}]}]}")
            .getJSONArray("messages").getJSONObject(0).getJSONArray("content");
        JSONObject bytes = content.getJSONObject(1).getJSONObject("source");
        assertEquals("base64 image/png AAAA",
            bytes.getString("type") + " " + bytes.getString("media_type") + " " + bytes.getString("data"));
        assertEquals("https://x.example/a.png", content.getJSONObject(2).getJSONObject("source").getString("url"));
    }

    @Test
    public void theCapLeavesRoomForThinking_andGoesBackWhenRefused() throws Exception {
        String user = "'messages':[{'role':'user','content':'Hi'}]";
        assertEquals(TaiMessagesFormat.DEFAULT_MAX_TOKENS, request("{'model':'m'," + user + "}").getInt("max_tokens"));
        JSONObject capped = request("{'model':'m','max_tokens':8," + user + "}");
        assertEquals(8 + TaiMessagesFormat.THINKING_ROOM, capped.getInt("max_tokens"));
        String refusal = "{'type':'error','error':{'type':'invalid_request_error','message':'max_tokens: 4104 > 4096'}}";
        assertEquals(8, TaiMessagesFormat.retryBody(capped, 400, refusal).getInt("max_tokens"));
        assertNull(TaiMessagesFormat.retryBody(capped, 400, "{'error':{'message':'model: nope'}}"));
        assertNull(TaiMessagesFormat.retryBody(capped, 429, refusal));
    }

    // ---------------------------------------------------------------- reply

    @Test
    public void aReplyReadsAsAChatCompletion() throws Exception {
        JSONObject completion = TaiMessagesFormat.reply(json("{'id':'msg_1','model':'m','content':["
            + "{'type':'thinking','thinking':'Hm.','signature':'x'},{'type':'text','text':'On it.'},"
            + "{'type':'tool_use','id':'toolu_1','name':'run','input':{'command':'ls'}}],'stop_reason':'tool_use',"
            + "'usage':{'input_tokens':5,'cache_read_input_tokens':100,'output_tokens':7}}"));
        JSONObject choice = completion.getJSONArray("choices").getJSONObject(0);
        JSONObject message = choice.getJSONObject("message");
        assertEquals("On it.", message.getString("content"));
        assertEquals("Hm.", message.getString("reasoning_content"));
        assertEquals("x", message.getJSONArray("reasoning_details").getJSONObject(0).getString("signature"));
        JSONObject call = message.getJSONArray("tool_calls").getJSONObject(0);
        assertEquals("toolu_1", call.getString("id"));
        assertEquals("ls", new JSONObject(call.getJSONObject("function").getString("arguments")).getString("command"));
        assertEquals("tool_calls", choice.getString("finish_reason"));
        assertEquals(105, completion.getJSONObject("usage").getInt("prompt_tokens"));
        assertEquals(7, completion.getJSONObject("usage").getInt("completion_tokens"));
    }

    // ---------------------------------------------------------------- stream

    @Test
    public void aStreamReadsAsChatChunks() throws Exception {
        Sink sink = new Sink();
        assertTrue(feed(sink,
            "{'type':'message_start','message':{'id':'msg_1','model':'m','usage':{'input_tokens':5,'output_tokens':1}}}",
            "{'type':'content_block_start','index':0,'content_block':{'type':'thinking','thinking':''}}",
            "{'type':'content_block_delta','index':0,'delta':{'type':'thinking_delta','thinking':'Hm.'}}",
            "{'type':'content_block_delta','index':0,'delta':{'type':'signature_delta','signature':'x'}}",
            "{'type':'content_block_stop','index':0}",
            "{'type':'ping'}",
            "{'type':'content_block_start','index':1,'content_block':{'type':'text','text':''}}",
            "{'type':'content_block_delta','index':1,'delta':{'type':'text_delta','text':'On '}}",
            "{'type':'content_block_delta','index':1,'delta':{'type':'text_delta','text':'it.'}}",
            "{'type':'content_block_stop','index':1}",
            "{'type':'content_block_start','index':2,'content_block':{'type':'tool_use','id':'toolu_1','name':'run','input':{}}}",
            "{'type':'content_block_delta','index':2,'delta':{'type':'input_json_delta','partial_json':''}}",
            "{'type':'content_block_delta','index':2,'delta':{'type':'input_json_delta','partial_json':'{\\'command\\':'}}",
            "{'type':'content_block_delta','index':2,'delta':{'type':'input_json_delta','partial_json':'\\'ls\\'}'}}",
            "{'type':'content_block_stop','index':2}",
            "{'type':'content_block_start','index':3,'content_block':{'type':'tool_use','id':'toolu_2','name':'ping','input':{}}}",
            "{'type':'content_block_stop','index':3}",
            "{'type':'something_new','index':9}",
            "{'type':'message_delta','delta':{'stop_reason':'tool_use'},'usage':{'output_tokens':9}}",
            "{'type':'message_stop'}"));
        assertEquals("On it.", sink.text("content"));
        assertEquals("Hm.", sink.text("reasoning_content"));
        JSONArray thoughts = new JSONArray(sink.text("reasoning_details"));
        assertEquals("Hm. x", thoughts.getJSONObject(0).getString("text") + " " + thoughts.getJSONObject(0).getString("signature"));
        assertEquals("0 toolu_1 run {'command':'ls'}|1 toolu_2 ping {}", sink.calls());
        JSONObject last = sink.events.get(sink.events.size() - 1);
        assertEquals("tool_calls", last.getJSONArray("choices").getJSONObject(0).getString("finish_reason"));
        assertEquals(5, last.getJSONObject("usage").getInt("prompt_tokens"));
        assertEquals(9, last.getJSONObject("usage").getInt("completion_tokens"));
        assertEquals(1, sink.done);
    }

    @Test
    public void anErrorInsideAStreamKeepsWhatItMeans() throws Exception {
        Sink sink = new Sink();
        assertTrue(feed(sink, "{'type':'error','error':{'type':'overloaded_error','message':'Overloaded'}}"));
        JSONObject failed = sink.events.get(0);
        assertEquals("overloaded_error", failed.getJSONObject("error").getString("code"));
        assertEquals(529, failed.getJSONObject("tai").getInt("_statusCode"));
    }

    /** What an agent sends after a result that showed a picture. */
    @Test
    public void aPictureAfterAResultJoinsItsTurn() throws Exception {
        JSONObject sent = request("{'model':'c','messages':[{'role':'user','content':'look'},"
            + "{'role':'assistant','content':'','tool_calls':[{'id':'a','type':'function','function':{'name':'read','arguments':'{}'}}]},"
            + "{'role':'tool','tool_call_id':'a','content':'Read image file'},"
            + "{'role':'user','content':[{'type':'text','text':'Attached image(s) from tool result:'},"
            + "{'type':'image_url','image_url':{'url':'data:image/png;base64,AAAA'}}]}],"
            + "'tools':[{'type':'function','function':{'name':'read','parameters':{'type':'object'}}}]}");

        assertEquals("user:text assistant:tool_use user:tool_result,text,image", outline(sent.getJSONArray("messages")));
        JSONObject source = sent.getJSONArray("messages").getJSONObject(2).getJSONArray("content").getJSONObject(2).getJSONObject("source");
        assertEquals("image/png", source.getString("media_type"));
        assertEquals("AAAA", source.getString("data"));
    }

    // ---------------------------------------------------------------- helpers

    @NonNull
    private static JSONObject json(@NonNull String singleQuoted) throws Exception {
        return new JSONObject(singleQuoted.replace("\\'", "\\\"").replace('\'', '"'));
    }

    @NonNull
    private static JSONObject request(@NonNull String chat) throws Exception {
        return TaiMessagesFormat.request(json(chat));
    }

    /** "user:text assistant:text,tool_use": the turns and the kinds of their blocks. */
    @NonNull
    private static String outline(@NonNull JSONArray messages) throws Exception {
        List<String> turns = new ArrayList<>();
        for (int i = 0; i < messages.length(); i++) {
            List<String> kinds = new ArrayList<>();
            JSONArray content = messages.getJSONObject(i).getJSONArray("content");
            for (int j = 0; j < content.length(); j++) kinds.add(content.getJSONObject(j).getString("type"));
            turns.add(messages.getJSONObject(i).getString("role") + ":" + String.join(",", kinds));
        }
        return String.join(" ", turns);
    }

    private static boolean feed(@NonNull Sink sink, @NonNull String... events) throws Exception {
        TaiMessagesFormat.Stream stream = new TaiMessagesFormat.Stream();
        boolean ended = false;
        for (String event : events) ended = TaiRemoteClient.deliver(json(event).toString(), stream, sink);
        return ended;
    }

    private static final class Sink implements TaiManager.OpenAiStreamSink {
        final List<JSONObject> events = new ArrayList<>();
        int done;

        @Override public void onEvent(@NonNull JSONObject event) { events.add(event); }

        @Override public void onDone() { done++; }

        private List<JSONObject> deltas() throws Exception {
            List<JSONObject> deltas = new ArrayList<>();
            for (JSONObject event : events) deltas.add(event.getJSONArray("choices").getJSONObject(0).getJSONObject("delta"));
            return deltas;
        }

        String text(@NonNull String field) throws Exception {
            StringBuilder text = new StringBuilder();
            for (JSONObject delta : deltas()) text.append(delta.optString(field, ""));
            return text.toString();
        }

        /** The calls as a reader of chunks puts them together: by index, the arguments piece by piece. */
        String calls() throws Exception {
            List<StringBuilder> calls = new ArrayList<>();
            for (JSONObject delta : deltas()) {
                JSONArray pieces = delta.optJSONArray("tool_calls");
                if (pieces == null) continue;
                JSONObject piece = pieces.getJSONObject(0);
                JSONObject function = piece.getJSONObject("function");
                int index = piece.getInt("index");
                if (index == calls.size()) {
                    calls.add(new StringBuilder(index + " " + piece.getString("id") + " " + function.getString("name") + " "));
                }
                calls.get(index).append(function.optString("arguments", ""));
            }
            return String.join("|", calls).replace('"', '\'');
        }
    }
}
