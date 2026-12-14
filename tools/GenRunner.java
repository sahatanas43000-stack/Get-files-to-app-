import com.getfilestoapp.*;
import java.nio.file.*;
import java.util.*;

/** CI helper: generates a runner project into an output dir so the template can be build-tested. */
public class GenRunner {
    public static void main(String[] a) throws Exception {
        Path assets = Paths.get(a[0]), out = Paths.get(a[1]);
        Map<String, String> t = new HashMap<>();
        for (String n : new String[]{"settings.gradle", "build.gradle", "gradle.properties", "app_build.gradle", "gitignore", "workflow.yml", "icon.xml"})
            t.put(n, Files.readString(assets.resolve(n + ".txt")));
        t.put("runner/AndroidManifest.xml", Files.readString(assets.resolve("runner/AndroidManifest.xml.txt")));
        t.put("runner/MainActivity.java", Files.readString(assets.resolve("runner/MainActivity.java.txt")));
        Map<String, String> scripts = new LinkedHashMap<>();
        scripts.put("hello.sh", "#!/data/data/com.termux/files/usr/bin/bash\necho hello from Termux\n");
        scripts.put("tool.py", "print('py ok')\n");
        Map<String, String> files = ProjectTemplate.build(RunnerProject.build("My Test Runner", scripts, t), t);
        for (Map.Entry<String, String> e : files.entrySet()) {
            Path p = out.resolve(e.getKey());
            Files.createDirectories(p.getParent());
            Files.writeString(p, e.getValue());
        }
        System.out.println("generated " + files.size() + " files");
    }
}
