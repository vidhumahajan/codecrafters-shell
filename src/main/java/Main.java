import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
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

            List<String> parts = parseInput(scanner.nextLine());

            if (parts.isEmpty()) {
                continue;
            }

            String outputFile = null;
            int redirectIndex = -1;

            for (int i = 0; i < parts.size(); i++) {
                if (parts.get(i).equals(">") || parts.get(i).equals("1>")) {
                    redirectIndex = i;

                    if (i + 1 < parts.size()) {
                        outputFile = parts.get(i + 1);
                    }

                    break;
                }
            }

            if (redirectIndex != -1) {
                parts = new ArrayList<>(parts.subList(0, redirectIndex));
            }

            if (parts.isEmpty()) {
                continue;
            }

            String command = parts.get(0);

            if (command.equals("exit")) {
                break;
            }

            PrintStream output = System.out;

            if (outputFile != null) {
                output = new PrintStream(new FileOutputStream(outputFile, false));
            }

            try {
                if (command.equals("echo")) {
                    output.println(String.join(" ", parts.subList(1, parts.size())));
                } else if (command.equals("type")) {
                    if (parts.size() < 2) {
                        continue;
                    }

                    String commandName = parts.get(1);

                    if (builtins.contains(commandName)) {
                        output.println(commandName + " is a shell builtin");
                    } else {
                        String path = findExecutable(commandName);

                        if (path != null) {
                            output.println(commandName + " is " + path);
                        } else {
                            output.println(commandName + ": not found");
                        }
                    }
                } else {
                    String executablePath = findExecutable(command);

                    if (executablePath == null) {
                        System.err.println(command + ": command not found");
                        continue;
                    }

                    ProcessBuilder processBuilder = new ProcessBuilder(parts);
                    processBuilder.redirectInput(ProcessBuilder.Redirect.INHERIT);
                    processBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);

                    if (outputFile != null) {
                        processBuilder.redirectOutput(new File(outputFile));
                    } else {
                        processBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    Process process = processBuilder.start();
                    process.waitFor();
                }
            } finally {
                if (outputFile != null) {
                    output.close();
                }
            }
        }
    }

    private static List<String> parseInput(String input) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean insideSingleQuotes = false;
        boolean insideDoubleQuotes = false;
        boolean argumentStarted = false;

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

            if (insideDoubleQuotes) {
                if (ch == '"') {
                    insideDoubleQuotes = false;
                } else if (ch == '\\' && i + 1 < input.length()) {
                    char next = input.charAt(i + 1);

                    if (next == '"' || next == '\\') {
                        current.append(next);
                        i++;
                    } else {
                        current.append('\\');
                    }
                } else {
                    current.append(ch);
                }

                argumentStarted = true;
                continue;
            }

            if (ch == '\\') {
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                } else {
                    current.append('\\');
                }

                argumentStarted = true;
            } else if (ch == '\'') {
                insideSingleQuotes = true;
                argumentStarted = true;
            } else if (ch == '"') {
                insideDoubleQuotes = true;
                argumentStarted = true;
            } else if (Character.isWhitespace(ch)) {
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