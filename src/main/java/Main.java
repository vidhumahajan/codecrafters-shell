import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class Main {
    private static final List<String> history = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            String input = reader.readLine();

            if (input == null) {
                break;
            }

            if (input.trim().isEmpty()) {
                continue;
            }

            history.add(input);

            List<String> commandParts = parseCommand(input);

            if (commandParts.isEmpty()) {
                continue;
            }

            String command = commandParts.get(0);

            switch (command) {
                case "exit":
                    return;

                case "echo":
                    System.out.println(String.join(" ", commandParts.subList(1, commandParts.size())));
                    break;

                case "pwd":
                    System.out.println(System.getProperty("user.dir"));
                    break;

                case "cd":
                    changeDirectory(commandParts);
                    break;

                case "type":
                    handleType(commandParts);
                    break;

                case "history":
                    handleHistory(commandParts);
                    break;

                default:
                    executeExternalCommand(commandParts);
                    break;
            }
        }
    }

    private static void handleHistory(List<String> commandParts) {
        int startIndex = 0;

        if (commandParts.size() > 1) {
            try {
                int count = Integer.parseInt(commandParts.get(1));

                if (count < history.size()) {
                    startIndex = history.size() - count;
                }
            } catch (NumberFormatException ignored) {
            }
        }

        for (int i = startIndex; i < history.size(); i++) {
            System.out.printf("%5d  %s%n", i + 1, history.get(i));
        }
    }

    private static void changeDirectory(List<String> commandParts) {
        if (commandParts.size() < 2) {
            return;
        }

        String directory = commandParts.get(1);

        if (directory.equals("~")) {
            directory = System.getenv("HOME");

            if (directory == null) {
                directory = System.getProperty("user.home");
            }
        }

        Path path = Paths.get(directory);

        if (!path.isAbsolute()) {
            path = Paths.get(System.getProperty("user.dir")).resolve(path);
        }

        path = path.normalize();

        if (Files.isDirectory(path)) {
            System.setProperty("user.dir", path.toAbsolutePath().toString());
        } else {
            System.out.println("cd: " + directory + ": No such file or directory");
        }
    }

    private static void handleType(List<String> commandParts) {
        if (commandParts.size() < 2) {
            return;
        }

        String target = commandParts.get(1);

        if (isBuiltin(target)) {
            System.out.println(target + " is a shell builtin");
            return;
        }

        String executablePath = findExecutable(target);

        if (executablePath != null) {
            System.out.println(target + " is " + executablePath);
        } else {
            System.out.println(target + ": not found");
        }
    }

    private static boolean isBuiltin(String command) {
        return command.equals("exit")
                || command.equals("echo")
                || command.equals("type")
                || command.equals("pwd")
                || command.equals("cd")
                || command.equals("history");
    }

    private static String findExecutable(String command) {
        String pathVariable = System.getenv("PATH");

        if (pathVariable == null) {
            return null;
        }

        String[] directories = pathVariable.split(File.pathSeparator);

        for (String directory : directories) {
            Path executable = Paths.get(directory, command);

            if (Files.isRegularFile(executable) && Files.isExecutable(executable)) {
                return executable.toString();
            }
        }

        return null;
    }

    private static void executeExternalCommand(List<String> commandParts) {
        String command = commandParts.get(0);
        String executablePath = findExecutable(command);

        if (executablePath == null) {
            System.out.println(command + ": command not found");
            return;
        }

        try {
            List<String> processCommand = new ArrayList<>(commandParts);
            processCommand.set(0, executablePath);

            ProcessBuilder processBuilder = new ProcessBuilder(processCommand);
            processBuilder.directory(new File(System.getProperty("user.dir")));
            processBuilder.inheritIO();

            Process process = processBuilder.start();
            process.waitFor();
        } catch (Exception e) {
            System.out.println(command + ": command not found");
        }
    }

    private static List<String> parseCommand(String input) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean insideSingleQuotes = false;
        boolean insideDoubleQuotes = false;
        boolean escaping = false;

        for (int i = 0; i < input.length(); i++) {
            char character = input.charAt(i);

            if (escaping) {
                current.append(character);
                escaping = false;
                continue;
            }

            if (character == '\\' && !insideSingleQuotes) {
                escaping = true;
                continue;
            }

            if (character == '\'' && !insideDoubleQuotes) {
                insideSingleQuotes = !insideSingleQuotes;
                continue;
            }

            if (character == '"' && !insideSingleQuotes) {
                insideDoubleQuotes = !insideDoubleQuotes;
                continue;
            }

            if (Character.isWhitespace(character) && !insideSingleQuotes && !insideDoubleQuotes) {
                if (current.length() > 0) {
                    parts.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(character);
            }
        }

        if (escaping) {
            current.append('\\');
        }

        if (current.length() > 0) {
            parts.add(current.toString());
        }

        return parts;
    }
}