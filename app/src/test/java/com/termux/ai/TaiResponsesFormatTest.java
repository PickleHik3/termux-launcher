package com.termux.ai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** OpenAI's Responses format against the chat-completions shape the rest of the app keeps. */
public class TaiResponsesFormatTest {
    private static final String TOOLS = "[{'type':'function','function':{'name':'run','description':'Runs it',"
        + "'parameters':{'type':'object','properties':{'command':{'type':'string'}}}}},"
        + "{'type':'function','function':{'name':'ping'}}]";
    /** A reply as the service streams it: a thought, words, a call, another thought, another call. */
    private static final String[] TWO_CALLS = {
        "{'type':'response.created','response':{'id':'resp_1','model':'m','status':'in_progress'}}",
        "{'type':'response.in_progress','response':{'id':'resp_1'}}",
        "{'type':'response.output_item.added','output_index':0,'item':{'type':'reasoning','id':'rs_1','summary':[]}}",
        "{'type':'response.reasoning_summary_part.added','output_index':0,'summary_index':0,'part':{'type':'summary_text','text':''}}",
        "{'type':'response.reasoning_summary_text.delta','output_index':0,'delta':'Hm.'}",
        "{'type':'response.reasoning_summary_part.added','output_index':0,'summary_index':1,'part':{'type':'summary_text','text':''}}",
        "{'type':'response.reasoning_summary_text.delta','output_index':0,'delta':'So.'}",
        "{'type':'response.output_item.done','output_index':0,'item':{'type':'reasoning','id':'rs_1','encrypted_content':'E1',"
            + "'summary':[{'type':'summary_text','text':'Hm.'},{'type':'summary_text','text':'So.'}]}}",
        "{'type':'response.output_item.added','output_index':1,'item':{'type':'message','id':'msg_1','role':'assistant','content':[]}}",
        "{'type':'response.output_text.delta','output_index':1,'delta':'On '}",
        "{'type':'response.output_text.delta','output_index':1,'delta':'it.'}",
        "{'type':'response.output_item.done','output_index':1,'item':{'type':'message','id':'msg_1','content':[{'type':'output_text','text':'On it.'}]}}",
        "{'type':'response.output_item.added','output_index':2,'item':{'type':'function_call','id':'fc_1','call_id':'call_1','name':'run','arguments':''}}",
        "{'type':'response.function_call_arguments.delta','output_index':2,'delta':'{\\'command\\':'}",
        "{'type':'response.function_call_arguments.delta','output_index':2,'delta':'\\'ls\\'}'}",
        "{'type':'response.function_call_arguments.done','output_index':2,'arguments':'{\\'command\\':\\'ls\\'}'}",
        "{'type':'response.output_item.done','output_index':2,'item':{'type':'function_call','id':'fc_1','call_id':'call_1','name':'run','arguments':'{\\'command\\':\\'ls\\'}'}}",
        "{'type':'response.output_item.added','output_index':3,'item':{'type':'reasoning','id':'rs_2','summary':[]}}",
        "{'type':'response.output_item.done','output_index':3,'item':{'type':'reasoning','id':'rs_2','summary':[]}}",
        "{'type':'response.output_item.added','output_index':4,'item':{'type':'function_call','id':'fc_2','call_id':'call_2','name':'ping','arguments':''}}",
        "{'type':'response.output_item.done','output_index':4,'item':{'type':'function_call','id':'fc_2','call_id':'call_2','name':'ping','arguments':''}}",
        "{'type':'response.something_new','output_index':9}",
        "{'type':'response.completed','response':{'id':'resp_1','status':'completed','output':["
            + "{'type':'reasoning','id':'rs_2','encrypted_content':'E2','summary':[]}],'usage':{'input_tokens':120,"
            + "'input_tokens_details':{'cached_tokens':100},'output_tokens':30,'output_tokens_details':{'reasoning_tokens':20},"
            + "'total_tokens':150}}}"};

    // ---------------------------------------------------------------- request

    @Test
    public void aChatGoesOutAsInstructionsInputAndTools() throws Exception {
        JSONObject body = request("{'model':'m','stream':true,'temperature':0.2,'reasoning_effort':'high','stop':['x'],"
            + "'stream_options':{'include_usage':true},'max_tokens':8,'tool_choice':'auto','tools':" + TOOLS + ",'messages':["
            + "{'role':'system','content':'Be brief.'},{'role':'user','content':[{'type':'text','text':'What is it?'},"
            + "{'type':'image_url','image_url':{'url':'data:image/png;base64,AAAA'}}]},"
            + "{'role':'assistant','content':'','tool_calls':[{'id':'call_1','type':'function','function':{'name':'ping','arguments':''}}]},"
            + "{'role':'tool','tool_call_id':'call_1','content':'pong'}]}");

        assertEquals("Be brief.", body.getString("instructions"));
        assertFalse(body.getBoolean("store"));
        assertTrue(body.getBoolean("stream"));
        assertEquals("reasoning.encrypted_content", body.getJSONArray("include").getString(0));
        assertEquals("high auto", body.getJSONObject("reasoning").getString("effort") + " "
            + body.getJSONObject("reasoning").getString("summary"));
        assertEquals(8 + TaiMessagesFormat.THINKING_ROOM, body.getInt("max_output_tokens"));
        for (String key : new String[] {"messages", "stop", "stream_options", "max_tokens", "reasoning_effort"}) {
            assertFalse(key, body.has(key));
        }
        assertEquals("user function_call function_call_output", outline(body.getJSONArray("input")));
        JSONArray parts = body.getJSONArray("input").getJSONObject(0).getJSONArray("content");
        assertEquals("input_text", parts.getJSONObject(0).getString("type"));
        assertEquals("data:image/png;base64,AAAA", parts.getJSONObject(1).getString("image_url"));
        JSONObject call = body.getJSONArray("input").getJSONObject(1);
        assertEquals("call_1 ping {}", call.getString("call_id") + " " + call.getString("name") + " " + call.getString("arguments"));
        assertFalse("the server's item id would ask for its thought", call.has("id"));
        assertEquals("pong", body.getJSONArray("input").getJSONObject(2).getString("output"));
        JSONObject tool = body.getJSONArray("tools").getJSONObject(0);
        assertEquals("function run Runs it", tool.getString("type") + " " + tool.getString("name") + " " + tool.getString("description"));
        assertFalse(tool.getBoolean("strict"));
        assertEquals("object", body.getJSONArray("tools").getJSONObject(1).getJSONObject("parameters").getString("type"));
    }

    @Test
    public void aPlainQuestionAsksForNoThought_andJsonModeNamesJson() throws Exception {
        JSONObject body = request("{'model':'m','response_format':{'type':'json_object'},'messages':[{'role':'user','content':'Hi'}]}");
        for (String key : new String[] {"reasoning", "include", "tools", "max_output_tokens", "instructions"}) assertFalse(key, body.has(key));
        assertEquals("json_object", body.getJSONObject("text").getJSONObject("format").getString("type"));
        assertTrue(body.getJSONArray("input").getJSONObject(1).getString("content").contains("JSON"));
    }

    // ---------------------------------------------------------------- stream

    @Test
    public void aStreamWithTextThoughtAndTwoCallsReadsAsChatChunks() throws Exception {
        Sink sink = stream(TWO_CALLS);
        assertEquals("On it.", sink.text("content"));
        assertEquals("Hm.\n\nSo.", sink.text("reasoning_content"));
        assertEquals("0 call_1 run {'command':'ls'}|1 call_2 ping {}", sink.calls());
        JSONArray thoughts = sink.details();
        assertEquals("E1 0 false", thought(thoughts.getJSONObject(0)));
        assertEquals("the seal that came at the end, at the place it had", "E2 1 true", thought(thoughts.getJSONObject(1)));
        JSONObject last = sink.events.get(sink.events.size() - 1);
        assertEquals("tool_calls", last.getJSONArray("choices").getJSONObject(0).getString("finish_reason"));
        assertEquals(1, sink.done);
    }

    @Test
    public void usageReadsInTheNamesOfChatCompletions() throws Exception {
        Sink sink = stream(TWO_CALLS);
        JSONObject usage = sink.events.get(sink.events.size() - 1).getJSONObject("usage");
        assertEquals(120, usage.getInt("prompt_tokens"));
        assertEquals(30, usage.getInt("completion_tokens"));
        assertEquals(150, usage.getInt("total_tokens"));
        assertEquals(100, usage.getJSONObject("prompt_tokens_details").getInt("cached_tokens"));
        assertEquals(20, usage.getJSONObject("completion_tokens_details").getInt("reasoning_tokens"));
    }

    @Test
    public void theNextRequestSendsEachThoughtBackBeforeWhatItCameBefore() throws Exception {
        Sink sink = stream(TWO_CALLS);
        JSONObject answer = new JSONObject().put("role", "assistant").put("content", sink.text("content"))
            .put("reasoning_details", sink.details()).put("tool_calls", new JSONArray()
                .put(call("call_1", "run", "{\"command\":\"ls\"}")).put(call("call_2", "ping", "{}")));
        JSONObject chat = json("{'model':'m','tools':" + TOOLS + ",'messages':[{'role':'user','content':'Look'}]}");
        chat.getJSONArray("messages").put(answer)
            .put(json("{'role':'tool','tool_call_id':'call_1','content':'a.txt'}"))
            .put(json("{'role':'tool','tool_call_id':'call_2','content':'pong'}"));

        JSONArray input = TaiResponsesFormat.request(chat).getJSONArray("input");
        assertEquals("user reasoning assistant function_call reasoning function_call function_call_output function_call_output",
            outline(input));
        JSONObject first = input.getJSONObject(1);
        assertEquals("rs_1 E1 2", first.getString("id") + " " + first.getString("encrypted_content") + " "
            + first.getJSONArray("summary").length());
        assertEquals("E2", input.getJSONObject(4).getString("encrypted_content"));
        assertEquals("On it.", input.getJSONObject(2).getString("content"));
    }

    @Test
    public void aThoughtWithNothingAfterItOrFromAnotherFormatStaysOut() throws Exception {
        JSONArray input = request("{'model':'m','messages':[{'role':'assistant','content':'','reasoning_details':["
            + "{'type':'reasoning.encrypted','data':'E','format':'openai-responses-v1','calls_before':0}]},"
            + "{'role':'assistant','content':'Done.','reasoning_details':["
            + "{'type':'reasoning.encrypted','data':'other'},{'type':'reasoning.text','text':'Hm.','signature':'x'},"
            + "{'type':'reasoning.encrypted','data':'late','format':'openai-responses-v1','calls_before':0,'after_text':true}]}]}")
            .getJSONArray("input");
        assertEquals("assistant", outline(input));
    }

    @Test
    public void aCutOffAnswerEndsForLength() throws Exception {
        Sink sink = stream("{'type':'response.output_text.delta','output_index':0,'delta':'Once'}",
            "{'type':'response.incomplete','response':{'status':'incomplete','incomplete_details':{'reason':'max_output_tokens'}}}");
        JSONObject last = sink.events.get(sink.events.size() - 1);
        assertEquals("length", last.getJSONArray("choices").getJSONObject(0).getString("finish_reason"));
        assertEquals(1, sink.done);
    }

    @Test
    public void aFailureInsideAStreamIsAnErrorWithoutTheKey() throws Exception {
        Sink failed = stream("{'type':'response.failed','response':{'status':'failed','error':{'code':'server_error',"
            + "'message':'Broke for sk-secret-123456'}}}");
        JSONObject error = failed.events.get(0);
        assertEquals("server_error", error.getJSONObject("error").getString("code"));
        assertEquals(500, error.getJSONObject("tai").getInt("_statusCode"));
        assertTrue(error.getJSONObject("tai").getBoolean(TaiRemoteClient.PASSING));
        assertFalse(error.toString().contains("sk-secret"));
        assertEquals(1, failed.done);

        Sink refused = stream("{'type':'error','code':'insufficient_quota','message':'You exceeded your current quota'}");
        assertEquals(429, refused.events.get(0).getJSONObject("tai").getInt("_statusCode"));
        assertFalse(refused.events.get(0).getJSONObject("tai").optBoolean(TaiRemoteClient.PASSING));
    }

    // ---------------------------------------------------------------- reply

    @Test
    public void aWholeReplyReadsAsAChatCompletion() throws Exception {
        JSONObject completion = TaiResponsesFormat.reply(json("{'id':'resp_1','model':'m','status':'completed','error':null,'output':["
            + "{'type':'reasoning','id':'rs_1','encrypted_content':'E','summary':[{'type':'summary_text','text':'Hm.'}]},"
            + "{'type':'message','content':[{'type':'output_text','text':'On it.'}]},"
            + "{'type':'function_call','id':'fc_1','call_id':'call_1','name':'run','arguments':'{}'}],"
            + "'usage':{'input_tokens':5,'output_tokens':7}}"));
        JSONObject choice = completion.getJSONArray("choices").getJSONObject(0);
        JSONObject message = choice.getJSONObject("message");
        assertEquals("On it.", message.getString("content"));
        assertEquals("Hm.", message.getString("reasoning_content"));
        assertEquals("E 0 false", thought(message.getJSONArray("reasoning_details").getJSONObject(0)));
        assertEquals("call_1", message.getJSONArray("tool_calls").getJSONObject(0).getString("id"));
        assertEquals("tool_calls", choice.getString("finish_reason"));
        assertEquals(5, completion.getJSONObject("usage").getInt("prompt_tokens"));
        assertNull(TaiResponsesFormat.failure(json("{'status':'completed','error':null,'output':[]}")));
    }

    // ---------------------------------------------------------------- errors and retries

    @Test
    public void aRefusedOptionalParameterIsLeftOut() throws Exception {
        JSONObject body = request("{'model':'m','temperature':0.2,'max_tokens':8,'reasoning_effort':'high','messages':[{'role':'user','content':'Hi'}]}");
        assertEquals("the room for thinking goes, not below what the server takes", TaiResponsesFormat.MIN_OUTPUT_TOKENS,
            retry(body, "Unsupported value: max_output_tokens is too large").getInt("max_output_tokens"));
        assertFalse(retry(body, "Unsupported parameter: 'temperature' is not supported with this model.").has("temperature"));
        JSONObject noSummary = retry(body, "Your organization must be verified to generate reasoning summaries.");
        assertEquals("{\"effort\":\"high\"}", noSummary.getJSONObject("reasoning").toString());
        assertFalse(retry(body, "Encrypted content is not supported with this model.").has("include"));
        assertFalse(retry(body, "Unsupported parameter: 'reasoning.effort' is not supported with this model.").has("reasoning"));
        assertNull(retry(body, "The model does not exist."));
        assertNull(TaiResponsesFormat.retryBody(body, 429, "temperature"));
    }

    @Test
    public void aThoughtTheServerCannotReadIsLeftOut() throws Exception {
        JSONObject body = request("{'model':'m','tools':" + TOOLS + ",'messages':[{'role':'assistant','content':'Done.','reasoning_details':["
            + "{'type':'reasoning.encrypted','data':'E','format':'openai-responses-v1','calls_before':0}]}]}");
        JSONObject retry = retry(body, "The encrypted content for item rs_1 could not be verified.");
        assertNotNull(retry);
        assertEquals("assistant", outline(retry.getJSONArray("input")));
        assertTrue(retry.has("include"));
    }

    // ---------------------------------------------------------------- helpers

    private static JSONObject retry(@NonNull JSONObject sent, @NonNull String message) throws Exception {
        return TaiResponsesFormat.retryBody(sent, 400, new JSONObject().put("error", new JSONObject().put("message", message)).toString());
    }

    @NonNull
    private static JSONObject json(@NonNull String singleQuoted) throws Exception {
        return new JSONObject(singleQuoted.replace("\\'", "\\\"").replace('\'', '"'));
    }

    @NonNull
    private static JSONObject request(@NonNull String chat) throws Exception {
        return TaiResponsesFormat.request(json(chat));
    }

    @NonNull
    private static JSONObject call(@NonNull String id, @NonNull String name, @NonNull String arguments) throws Exception {
        return new JSONObject().put("id", id).put("type", "function")
            .put("function", new JSONObject().put("name", name).put("arguments", arguments));
    }

    /** "data calls_before after_text" of a kept thought. */
    @NonNull
    private static String thought(@NonNull JSONObject detail) throws Exception {
        return detail.getString("data") + " " + detail.getInt("calls_before") + " " + detail.getBoolean("after_text");
    }

    /** "user reasoning function_call": each item by its type, a message by its role. */
    @NonNull
    private static String outline(@NonNull JSONArray input) throws Exception {
        List<String> items = new ArrayList<>();
        for (int i = 0; i < input.length(); i++) {
            JSONObject item = input.getJSONObject(i);
            items.add(item.has("type") ? item.getString("type") : item.getString("role"));
        }
        return String.join(" ", items);
    }

    @NonNull
    private static Sink stream(@NonNull String... events) throws Exception {
        TaiResponsesFormat.Stream stream = new TaiResponsesFormat.Stream();
        Sink sink = new Sink();
        boolean ended = false;
        for (String event : events) {
            ended = TaiRemoteClient.deliverResponses(json(event).toString(), stream, "sk-secret-123456", sink);
        }
        assertTrue(ended);
        return sink;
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

        JSONArray details() throws Exception {
            JSONArray details = new JSONArray();
            for (JSONObject delta : deltas()) {
                JSONArray some = delta.optJSONArray("reasoning_details");
                for (int i = 0; some != null && i < some.length(); i++) details.put(some.get(i));
            }
            return details;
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
