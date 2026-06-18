import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

public class Main {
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

            List<String> commandParts = parseCommand(input);

            if (commandParts.isEmpty()) {
                continue;
            }

            String command = commandParts.get(0);

            switch (command) {
                case "exit":
                    return;

                case "echo":
                    handleEcho(commandParts);
                    break;

                case "type":
                    handleType(commandParts);
                    break;

                case "pwd":
                    System.out.println(
                            Paths.get("")
                                    .toAbsolutePath()
                                    .normalize()
                    );
                    break;

                default:
                    executeExternalCommand(commandParts);
                    break;
            }
        }
    }

    private static void handleEcho(List<String> commandParts) {
        if (commandParts.size() == 1) {
            System.out.println();
            return;
        }

        System.out.println(
                String.join(
                        " ",
                        commandParts.subList(1, commandParts.size())
                )
        );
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
                || command.equals("pwd");
    }

    private static String findExecutable(String command) {
        String pathVariable = System.getenv("PATH");

        if (pathVariable == null) {
            return null;
        }

        String[] directories =
                pathVariable.split(File.pathSeparator);

        for (String directory : directories) {
            Path executable = Paths.get(directory, command);

            if (Files.isRegularFile(executable)
                    && Files.isExecutable(executable)) {
                return executable.toString();
            }
        }

        return null;
    }

    private static void executeExternalCommand(
            List<String> commandParts
    ) {
        String command = commandParts.get(0);
        String executablePath = findExecutable(command);

        if (executablePath == null) {
            System.out.println(command + ": command not found");
            return;
        }

        try {
            List<String> processCommand =
                    new ArrayList<>(commandParts);

            processCommand.set(0, executablePath);

            ProcessBuilder processBuilder =
                    new ProcessBuilder(processCommand);

            processBuilder.inheritIO();

            Process process = processBuilder.start();
            process.waitFor();
        } catch (Exception exception) {
            System.out.println(command + ": command not found");
        }
    }

    private static List<String> parseCommand(String input) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean insideSingleQuotes = false;
        boolean insideDoubleQuotes = false;
        boolean escaping = false;
        boolean tokenStarted = false;

        for (int i = 0; i < input.length(); i++) {
            char character = input.charAt(i);

            if (escaping) {
                current.append(character);
                escaping = false;
                tokenStarted = true;
                continue;
            }

            if (character == '\\' && !insideSingleQuotes) {
                escaping = true;
                tokenStarted = true;
                continue;
            }

            if (character == '\''
                    && !insideDoubleQuotes) {
                insideSingleQuotes = !insideSingleQuotes;
                tokenStarted = true;
                continue;
            }

            if (character == '"'
                    && !insideSingleQuotes) {
                insideDoubleQuotes = !insideDoubleQuotes;
                tokenStarted = true;
                continue;
            }

            if (Character.isWhitespace(character)
                    && !insideSingleQuotes
                    && !insideDoubleQuotes) {
                if (tokenStarted) {
                    parts.add(current.toString());
                    current.setLength(0);
                    tokenStarted = false;
                }

                continue;
            }

            current.append(character);
            tokenStarted = true;
        }

        if (escaping) {
            current.append('\\');
        }

        if (tokenStarted) {
            parts.add(current.toString());
        }

        return parts;
    }
}