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

            String input = scanner.nextLine();
            List<String> parts = parseInput(input);

            if (parts.isEmpty()) {
                continue;
            }

            String command = parts.get(0);

            if (command.equals("exit")) {
                break;
            }

            if (command.equals("echo")) {
                System.out.println(String.join(" ", parts.subList(1, parts.size())));
            } else if (command.equals("type")) {
                if (parts.size() < 2) {
                    continue;
                }

                String commandName = parts.get(1);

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

                ProcessBuilder processBuilder = new ProcessBuilder(parts);
                processBuilder.inheritIO();

                Process process = processBuilder.start();
                process.waitFor();
            }
        }
    }

    private static List<String> parseInput(String input) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean insideSingleQuotes = false;
        boolean insideDoubleQuotes = false;
        boolean argumentStarted = false;
        boolean escaping = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (insideSingleQuotes) {
                if (ch == '\'') {
                    insideSingleQuotes = false;
                } else {
                    current.append(ch);
                }

                argumentStarted = true;
                continue;
            }

            if (escaping) {
                current.append(ch);
                escaping = false;
                argumentStarted = true;
                continue;
            }

            if (ch == '\\' && !insideDoubleQuotes) {
                escaping = true;
                argumentStarted = true;
            } else if (ch == '\'' && !insideDoubleQuotes) {
                insideSingleQuotes = true;
                argumentStarted = true;
            } else if (ch == '"') {
                insideDoubleQuotes = !insideDoubleQuotes;
                argumentStarted = true;
            } else if (Character.isWhitespace(ch) && !insideDoubleQuotes) {
                if (argumentStarted) {
                    parts.add(current.toString());
                    current.setLength(0);
                    argumentStarted = false;
                }
            } else {
                current.append(ch);
                argumentStarted = true;
            }
        }

        if (escaping) {
            current.append('\\');
        }

        if (argumentStarted) {
            parts.add(current.toString());
        }

        return parts;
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