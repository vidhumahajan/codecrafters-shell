import java.util.Scanner;
import java.util.Arrays;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

public class Main {
    private static final List<String> BUILTINS = Arrays.asList("exit", "echo", "type", "pwd");

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            // Handle end of file (Ctrl+D)
            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();

            // Ignore empty input
            if (input.isEmpty()) {
                continue;
            }

            String[] parts = input.split("\\s+");
            String command = parts[0];

            if (command.equals("exit")) {
                break;
            } else if (command.equals("pwd")) {
                // Get the absolute path of the current directory
                String currentWorkingDirectory = Paths.get("").toAbsolutePath().toString();
                System.out.println(currentWorkingDirectory);
            } else if (command.equals("echo")) {
                System.out.println(input.substring(4).trim());
            } else if (command.equals("type")) {
                if (parts.length < 2) {
                    continue;
                }
                String target = parts[1];
                if (BUILTINS.contains(target)) {
                    System.out.println(target + " is a shell builtin");
                } else {
                    String pathMatch = findInPath(target);
                    if (pathMatch != null) {
                        System.out.println(target + " is " + pathMatch);
                    } else {
                        System.out.println(target + ": not found");
                    }
                }
            } else {
                System.out.println(input + ": command not found");
            }
        }

        scanner.close();
    }

    // Searches directories in PATH for an executable matching `command`
    private static String findInPath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return null;
        }

        for (String dir : pathEnv.split(java.io.File.pathSeparator)) {
            Path candidate = Paths.get(dir, command);
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return candidate.toString();
            }
        }
        return null;
    }
}