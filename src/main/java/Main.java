import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class Main {

    private static final Set<String> BUILTINS =
            new HashSet<>(Arrays.asList("exit", "echo", "type", "pwd"));

    public static void main(String[] args) throws Exception {

        BufferedReader reader =
                new BufferedReader(new InputStreamReader(System.in));

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            String input = reader.readLine();

            if (input == null) {
                break;
            }

            input = input.trim();

            if (input.isEmpty()) {
                continue;
            }

            String[] parts = input.split("\\s+");
            String command = parts[0];

            if (command.equals("exit")) {
                int exitCode = 0;

                if (parts.length > 1) {
                    try {
                        exitCode = Integer.parseInt(parts[1]);
                    } catch (NumberFormatException ignored) {
                    }
                }

                System.exit(exitCode);
            }

            if (command.equals("echo")) {
                if (parts.length > 1) {
                    System.out.println(
                            String.join(" ", Arrays.copyOfRange(parts, 1, parts.length))
                    );
                } else {
                    System.out.println();
                }

                continue;
            }

            if (command.equals("pwd")) {
                String currentDirectory =
                        Paths.get("").toAbsolutePath().normalize().toString();

                System.out.println(currentDirectory);
                continue;
            }

            if (command.equals("type")) {
                if (parts.length < 2) {
                    continue;
                }

                String targetCommand = parts[1];

                if (BUILTINS.contains(targetCommand)) {
                    System.out.println(targetCommand + " is a shell builtin");
                } else {
                    String executablePath = findExecutable(targetCommand);

                    if (executablePath != null) {
                        System.out.println(
                                targetCommand + " is " + executablePath
                        );
                    } else {
                        System.out.println(targetCommand + ": not found");
                    }
                }

                continue;
            }

            String executablePath = findExecutable(command);

            if (executablePath == null) {
                System.out.println(command + ": command not found");
                continue;
            }

            String[] processCommand = parts.clone();
            processCommand[0] = executablePath;

            try {
                ProcessBuilder processBuilder =
                        new ProcessBuilder(processCommand);

                processBuilder.inheritIO();

                Process process = processBuilder.start();
                process.waitFor();
            } catch (Exception exception) {
                System.out.println(command + ": command not found");
            }
        }
    }

    private static String findExecutable(String command) {

        String pathVariable = System.getenv("PATH");

        if (pathVariable == null || pathVariable.isEmpty()) {
            return null;
        }

        String[] directories =
                pathVariable.split(File.pathSeparator);

        for (String directory : directories) {
            Path executablePath =
                    Paths.get(directory, command);

            if (Files.isRegularFile(executablePath)
                    && Files.isExecutable(executablePath)) {
                return executablePath.toAbsolutePath().normalize().toString();
            }
        }

        return null;
    }
}