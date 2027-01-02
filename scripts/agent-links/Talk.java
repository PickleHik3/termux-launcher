import com.termux.app.assistant.link.*;

import java.io.File;
import java.util.*;

/** One turn of an agent through the launcher's own link, for record.py: Talk AGENT PROGRAM FOLDER HOME yes|no WORDS. */
public class Talk {
    public static void main(String[] a) throws Exception {
        CodingAgent agent = CodingAgent.of(a[0]);
        String model = System.getenv().getOrDefault("MODEL", "");
        AgentLink link = AgentLink.start(agent, new File(a[1]), new File(a[2]), agent == CodingAgent.PI ? "fake/fake-agent" : model.isEmpty() ? null : model, null, null, new File(a[3], "own"), null, (argv, folder, more) -> {
            ProcessBuilder its = new ProcessBuilder(argv).directory(folder).redirectError(new File(a[3], "errors.txt"));
            its.environment().putAll(more);
            return its.start();
        }, Process::destroy);
        AgentEnd end = link.turn(a[5], new AgentHost() {
            @Override public void session(String id) { }
            @Override public void says(String more) { }
            @Override public void thinks(String words) { }
            @Override public void begins(String id, AgentCall call) { }
            @Override public String refuses(String id, AgentCall call) { return a[4].equals("yes") ? null : "The user did not allow this."; }
            @Override public void ends(String id, String printed, Integer exit, boolean failed) { }
            @Override public List<String> heard() { return Collections.emptyList(); }
        });
        System.out.println(end.how + " " + end.why);
        link.close();
        System.exit(0);
    }
}
