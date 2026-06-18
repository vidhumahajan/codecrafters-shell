import java.io.*;
import java.util.*;

public class Main {
    public static void main(String[] args) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        String line;

        while (true) {
            System.out.print("$ ");
            System.out.flush();
            line = reader.readLine();
            if (line == null) break;
            line = line.trim();
            if (line.isEmpty()) continue;

            // Handle pipelines
            if (line.contains("|")) {
                handlePipeline(line);
            } else {
                handleCommand(line, System.in, System.out);
            }
        }
    }

    private static void handlePipeline(String line) throws Exception {
        String[] commands = line.split("\\|");
        List<Process> processes = new ArrayList<>();
        InputStream lastOutput = null;

        for (int i = 0; i < commands.length; i++) {
            String cmd = commands[i].trim();
            String[] parts = parseArgs(cmd);

            // Handle builtins that appear in pipeline — run in subprocess via shell
            ProcessBuilder pb = new ProcessBuilder(parts);
            pb.environment().putAll(System.getenv());
            pb.redirectErrorStream(false);

            if (i == 0) {
                pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
            }
            if (i == commands.length - 1) {
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            }

            Process p = pb.start();

            if (lastOutput != null) {
                final InputStream in = lastOutput;
                final OutputStream out = p.getOutputStream();
                Thread t = new Thread(() -> {
                    try {
                        in.transferTo(out);
                        out.close();
                    } catch (IOException ignored) {}
                });
                t.start();
            }

            lastOutput = p.getInputStream();
            processes.add(p);
        }

        // Drain last process output to stdout
        if (lastOutput != null) {
            lastOutput.transferTo(System.out);
            System.out.flush();
        }

        for (Process p : processes) {