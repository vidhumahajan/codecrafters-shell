import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        Set<String> builtins = Set.of("echo", "exit", "type");

        while (true) {
            System.out.print("$ ");

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            String[] parts = input.split("\\s+");
            String command = parts[0];

            if (command.equals("exit")) {
                break;
            }

            if (command.equals("echo")) {
                System.out.println(input.length() > 5 ? input.substring(5) : "");
            } else if (command.equals("type")) {
                if (parts.length < 2) {
                    continue;
                }

                String commandName = parts[1];

                if (builtins.contains(commandName)) {
                    System.out.println(commandName + " is a shell builtin");
                } else {
                    String path = findExecutable(commandName);

                    if (path != null) {
                        System.out.println(commandName + " is " + path);
                    } else {
                        System.out.println(commandName + ": not found");
                    }
                }
            } else {
                String executablePath = findExecutable(command);

                if (executablePath == null) {
                    System.out.println(command + ": command not found");
                    continue;
                }

                List<String> processCommand = new ArrayList<>();
                processCommand.add(command);

                for (int i = 1; i < parts.length; i++) {
                    processCommand.add(parts[i]);
                }

                ProcessBuilder processBuilder = new ProcessBuilder(processCommand);
                processBuilder.environment().put("PATH", System.getenv("PATH"));
                processBuilder.inheritIO();

                Process process = processBuilder.start();
                process.waitFor();
            }
        }
    }

    private static String findExecutable(String commandName) {
        String pathVariable = System.getenv("PATH");

        if (pathVariable == null) {
            return null;
        }

        String[] directories = pathVariable.split(File.pathSeparator);

        for (String directory : directories) {
            File file = new File(directory, commandName);

            if (file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }
}