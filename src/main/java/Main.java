import java.util.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;

public class Main {
    private static final List<String> BUILTINS = Arrays.asList("exit", "echo", "type", "pwd");

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            // If there's a pipe, treat this as a multi-command pipeline
            String[] stages = input.split("\\|");
            if (stages.length > 1) {
                runPipeline(stages);
                continue;
            }

            String[] parts = input.split("\\s+");
            String command = parts[0];

            if (command.equals("exit")) {
                break;
            } else if (command.equals("pwd")) {
                System.out.println(Paths.get("").toAbsolutePath().toString());
            } else if (command.equals("echo")) {
                System.out.println(input.substring(4).trim());
            } else if (command.equals("type")) {
                if (parts.length < 2) continue;
                String target = parts[1];
                if (BUILTINS.contains(target)) {
                    System.out.println(target + " is a shell builtin");
                } else {
                    String pathMatch = findInPath(target);
                    System.out.println(pathMatch != null
                        ? target + " is " + pathMatch
                        : target + ": not found");
                }
            } else {
                runExternal(parts);
            }
        }

        scanner.close();
    }

    // Run a single external command, inheriting this process's stdin/stdout/stderr
    private static void runExternal(String[] parts) {
        try {
            ProcessBuilder pb = new ProcessBuilder(parts);
            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            Process process = pb.start();
            process.waitFor();
        } catch (IOException e) {
            System.out.println(parts[0] + ": command not found");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // Run a chain of commands separated by "|", piping output stage to stage
    private static void runPipeline(String[] stageStrings) {
        List<ProcessBuilder> builders = new ArrayList<>();

        try {
            for (String stage : stageStrings) {
                String[] stageParts = stage.trim().split("\\s+");
                builders.add(new ProcessBuilder(stageParts));
            }

            // First stage reads from our stdin, last stage writes to our stdout
            builders.get(0).redirectInput(ProcessBuilder.Redirect.INHERIT);
            builders.get(builders.size() - 1).redirectOutput(ProcessBuilder.Redirect.INHERIT);
            for (ProcessBuilder pb : builders) {
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            }

            List<Process> processes = ProcessBuilder.startPipeline(builders);
            for (Process p : processes) {
                p.waitFor();
            }
        } catch (IOException e) {
            System.out.println(e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String findInPath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;

        for (String dir : pathEnv.split(File.pathSeparator)) {
            Path candidate = Paths.get(dir, command);
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return candidate.toString();
            }
        }
        return null;
    }
}