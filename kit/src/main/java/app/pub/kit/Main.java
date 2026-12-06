package app.pub.kit;

import app.pub.core.AppPackage;
import app.pub.core.ChecksReport;
import app.pub.core.DeviceProfile;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * pub-kit: packs, unpacks and checks PUB apps on a computer.
 *
 * <pre>
 * pub-kit check  &lt;folder | file.pubapp&gt; [--device &lt;file&gt;]
 * pub-kit pack   &lt;folder&gt; [-o &lt;file.pubapp&gt;] [--device &lt;file&gt;]
 * pub-kit unpack &lt;file.pubapp&gt; &lt;folder&gt;
 * </pre>
 *
 * Exit code 0: fine. 1: the app has errors (nothing is written by pack). 2: the command could not run.
 */
public final class Main {
    private Main() {}

    static final String NAME = "pub-kit";
    static String version() { return "1.0"; }

    static final String USAGE = String.join("\n",
        NAME + " " + version() + ": pack, unpack and check PUB apps (format " + AppPackage.FORMAT + " " + AppPackage.FORMAT_VERSION + ", runtime " + AppPackage.RUNTIME + ")",
        "",
        "  " + NAME + " check  <folder | file" + AppPackage.EXTENSION + "> [--device <file>]",
        "      Validate the app, start it, and run its behavior checks on the engine the phone uses.",
        "  " + NAME + " pack   <folder> [-o <file" + AppPackage.EXTENSION + ">] [--device <file>]",
        "      Check a project folder and, when it has no errors, write the package file to import in PUB.",
        "  " + NAME + " unpack <file" + AppPackage.EXTENSION + "> <folder>",
        "      Turn a package (for example one exported from PUB) into a project folder to edit.",
        "",
        "A project folder holds app.json, main.js and, optionally, tests.json, icon.json and assets/.",
        "--device takes the authoring guide saved from PUB (Settings, Build on a computer) or a device JSON file.",
        "Without it, " + NAME + " looks for pub-authoring-guide.md or device.json beside the project, above it or in the kit folder, and otherwise uses a typical phone.");

    public static void main(String[] args) {
        PrintStream out = new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
        System.exit(run(args, out, Path.of("").toAbsolutePath()));
    }

    /** The whole tool, for the command line and for tests. Paths in [args] are relative to [cwd]. */
    static int run(String[] args, PrintStream out, Path cwd) {
        List<String> positional = new ArrayList<>();
        String device = null, output = null;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if (arg.equals("--device") || arg.equals("-o") || arg.equals("--output")) {
                if (i + 1 >= args.length) { out.println(arg + " needs a file."); return 2; }
                if (arg.equals("--device")) device = args[++i]; else output = args[++i];
            } else if (arg.startsWith("-") && !arg.equals("-h") && !arg.equals("--help")) {
                out.println("Unknown option " + arg + ".\n\n" + USAGE); return 2;
            } else positional.add(arg);
        }
        String command = positional.isEmpty() ? "help" : positional.get(0);
        try {
            switch (command) {
                case "check":
                    if (positional.size() != 2) { out.println(USAGE); return 2; }
                    return check(cwd.resolve(positional.get(1)), device == null ? null : cwd.resolve(device), cwd, out) != null ? 0 : 1;
                case "pack": {
                    if (positional.size() != 2) { out.println(USAGE); return 2; }
                    Path folder = cwd.resolve(positional.get(1)).normalize();
                    if (!Files.isDirectory(folder)) { out.println(folder + " is not a folder. pack takes a project folder."); return 2; }
                    AppPackage pkg = check(folder, device == null ? null : cwd.resolve(device), cwd, out);
                    if (pkg == null) { out.println("Nothing was written."); return 1; }
                    Path file = output != null ? cwd.resolve(output) : folder.toAbsolutePath().getParent().resolve(AppPackage.fileName(pkg.app.name));
                    if (file.getParent() != null) Files.createDirectories(file.getParent());
                    Files.writeString(file, pkg.toJson(), StandardCharsets.UTF_8);
                    out.println("Wrote " + file);
                    out.println("To put it on the phone: send the file to the phone (USB, a cloud drive, a message to yourself), then in PUB tap Import on the home screen, then Choose file.");
                    return 0;
                }
                case "unpack": {
                    if (positional.size() != 3) { out.println(USAGE); return 2; }
                    AppPackage pkg;
                    try { pkg = AppPackage.parse(readFile(cwd.resolve(positional.get(1)))); }
                    catch (IllegalArgumentException error) { out.println(error.getMessage()); return 1; }
                    Path folder = cwd.resolve(positional.get(2));
                    ProjectFolder.write(pkg, folder);
                    for (String note : pkg.notes) out.println("Note: " + note);
                    out.println("Unpacked " + pkg.app.name + " into " + folder);
                    return 0;
                }
                case "version": case "--version":
                    out.println(NAME + " " + version()); return 0;
                case "help": case "-h": case "--help":
                    out.println(USAGE); return 0;
                default:
                    out.println("Unknown command " + command + ".\n\n" + USAGE); return 2;
            }
        } catch (ProjectFolder.Problem problem) {
            out.println(problem.getMessage());
            return 2;
        } catch (IOException error) {
            out.println("Could not read or write: " + ProjectFolder.firstLine(error.toString()));
            return 2;
        }
    }

    /** Prints the report of [path] (a project folder or a package file). Returns the package when it has no errors, else null. */
    private static AppPackage check(Path path, Path deviceFile, Path cwd, PrintStream out) throws IOException {
        AppPackage pkg;
        try {
            pkg = AppPackage.parse(Files.isDirectory(path) ? ProjectFolder.read(path) : readFile(path));
        } catch (ProjectFolder.Problem | IllegalArgumentException error) {
            out.println(error.getMessage());
            out.println();
            out.println("RESULT: FAILED. The app could not be read, so nothing was run.");
            return null;
        }
        Device device = Device.find(deviceFile, path, cwd);
        Checker.Result result = Checker.check(pkg, device.json);
        for (String line : result.info) out.println(line);
        out.println("Phone: " + device.label);
        if (!result.screen.isEmpty()) {
            out.println();
            out.println("First screen, as text:");
            for (String line : result.screen) out.println("  | " + line);
        }
        if (result.checks != null) {
            out.println();
            out.println("Behavior checks: " + result.checks.passed + " of " + result.checks.total + " passed");
            for (ChecksReport.Entry entry : result.checks.results) out.println((entry.passed ? "  ok    " : "  FAIL  ") + entry.name);
        }
        list(out, "Errors", result.errors);
        list(out, "Warnings", result.warnings);
        out.println();
        out.println(result.ok()
            ? "RESULT: OK. This says the app starts and its checks pass; it cannot show how the screen looks or test hardware. Try it on the phone before relying on it."
            : "RESULT: FAILED. Fix the errors and run the check again.");
        return result.ok() ? pkg : null;
    }

    private static void list(PrintStream out, String title, List<String> items) {
        if (items.isEmpty()) return;
        out.println();
        out.println(title + " (" + items.size() + "):");
        for (int i = 0; i < items.size(); i++) out.println("  " + (i + 1) + ". " + items.get(i));
    }

    static String readFile(Path file) throws IOException {
        if (!Files.isRegularFile(file)) throw new ProjectFolder.Problem(file + " does not exist.");
        if (Files.size(file) > AppPackage.MAX_BYTES) throw new ProjectFolder.Problem(file + " is too large to be a PUB app.");
        return Files.readString(file, StandardCharsets.UTF_8);
    }

    /** The phone the app is checked for, and where that came from. */
    static final class Device {
        final JsonObject json;
        final String label;

        private Device(JsonObject json, String label) { this.json = json; this.label = label; }

        static final String[] NAMES = {"pub-authoring-guide.md", "device.json"};

        /** [explicit] when given; else the first profile beside the project, above it or in [cwd]; else a typical phone. */
        static Device find(Path explicit, Path project, Path cwd) throws IOException {
            if (explicit != null) {
                JsonObject profile = Files.isRegularFile(explicit) ? DeviceProfile.extract(readFile(explicit)) : null;
                if (profile == null) throw new ProjectFolder.Problem(explicit + " holds no device profile. Give the authoring guide saved from PUB, or a JSON file with the device context.");
                return new Device(profile, describe(profile) + " (from " + explicit.getFileName() + ")");
            }
            List<Path> folders = new ArrayList<>();
            Path start = Files.isDirectory(project) ? project : project.toAbsolutePath().getParent();
            for (Path folder = start; folder != null && folders.size() < 3; folder = folder.getParent()) folders.add(folder);
            if (!folders.contains(cwd)) folders.add(cwd);
            Path kit = kitFolder();
            if (kit != null && !folders.contains(kit)) folders.add(kit);
            for (Path folder : folders) for (String name : NAMES) {
                Path file = folder.resolve(name);
                if (!Files.isRegularFile(file) || Files.size(file) > 4_000_000) continue;
                JsonObject profile = DeviceProfile.extract(Files.readString(file, StandardCharsets.UTF_8));
                if (profile != null) return new Device(profile, describe(profile) + " (from " + file.getFileName() + ")");
            }
            return new Device(DeviceProfile.generic(), "a typical phone. For the user's own phone, save the authoring guide from PUB (Settings, Build on a computer) and put it beside the project or in the kit folder.");
        }

        /** The authoring kit this tool was started from (the folder above tools/pub-kit.jar), where a saved guide may sit. */
        private static Path kitFolder() {
            try {
                Path jar = Path.of(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                Path tools = jar.getFileName().toString().endsWith(".jar") ? jar.toAbsolutePath().getParent() : null;
                return tools == null ? null : tools.getParent();
            } catch (Exception unknown) { return null; }
        }

        private static String describe(JsonObject profile) {
            String name = (text(profile.get("manufacturer")) + " " + text(profile.get("model"))).strip();
            String screen = profile.has("screenWidthDp") && profile.has("screenHeightDp") ? text(profile.get("screenWidthDp")) + " x " + text(profile.get("screenHeightDp")) + " dp" : "";
            return (name.isEmpty() ? "a phone" : name) + (screen.isEmpty() ? "" : ", " + screen);
        }

        private static String text(JsonElement value) { return value != null && value.isJsonPrimitive() ? value.getAsString() : ""; }
    }
}
