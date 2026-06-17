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

            String stdoutFile = null;
            String stderrFile = null;
            boolean appendStdout = false;
            boolean appendStderr = false;

            List<String> commandParts = new ArrayList<>();

            for (int i = 0; i < parts.size(); i++) {
                String part = parts.get(i);

                if ((part.equals(">") || part.equals("1>"))
                        && i + 1 < parts.size()) {
                    stdoutFile = parts.get(++i);
                    appendStdout = false;
                } else if ((part.equals(">>") || part.equals("1>>"))
                        && i + 1 < parts.size()) {
                    stdoutFile = parts.get(++i);
                    appendStdout = true;
                } else if (part.equals("2>")
                        && i + 1 < parts.size()) {
                    stderrFile = parts.get(++i);
                    appendStderr = false;
                } else if (part.equals("2>>")
                        && i + 1 < parts.size()) {
                    stderrFile = parts.get(++i);
                    appendStderr = true;
                } else {
                    commandParts.add(part);
                }
            }

            if (commandParts.isEmpty()) {
                continue;
            }

            String command = commandParts.get(0);

            if (command.equals("exit")) {
                break;
            }

            PrintStream output = System.out;
            PrintStream error = System.err;

            if (stdoutFile != null) {
                output = new PrintStream(
                        new FileOutputStream(stdoutFile, appendStdout)
                );
            }

            if (stderrFile != null) {
                error = new PrintStream(
                        new FileOutputStream(stderrFile, appendStderr)
                );
            }

            try {
                if (command.equals("echo")) {
                    output.println(
                            String.join(
                                    " ",
                                    commandParts.subList(1, commandParts.size())
                            )
                    );
                } else if (command.equals("type")) {
                    if (commandParts.size() < 2) {
                        continue;
                    }

                    String commandName = commandParts.get(1);

                    if (builtins.contains(commandName)) {
                        output.println(commandName + " is a shell builtin");
                    } else {
                        String path = findExecutable(commandName);

                        if (path != null) {
                            output.println(commandName + " is " + path);
                        } else {
                            error.println(commandName + ": not found");
                        }
                    }
                } else {
                    String executablePath = findExecutable(command);

                    if (executablePath == null) {
                        error.println(command + ": command not found");
                        continue;
                    }

                    ProcessBuilder processBuilder =
                            new ProcessBuilder(commandParts);

                    processBuilder.redirectInput(
                            ProcessBuilder.Redirect.INHERIT
                    );

                    if (stdoutFile != null) {
                        File file = new File(stdoutFile);

                        if (appendStdout) {
                            processBuilder.redirectOutput(
                                    ProcessBuilder.Redirect.appendTo(file)
                            );
                        } else {
                            processBuilder.redirectOutput(file);
                        }
                    } else {
                        processBuilder.redirectOutput(
                                ProcessBuilder.Redirect.INHERIT
                        );
                    }

                    if (stderrFile != null) {
                        File file = new File(stderrFile);

                        if (appendStderr) {
                            processBuilder.redirectError(
                                    ProcessBuilder.Redirect.appendTo(file)
                            );
                        } else {
                            processBuilder.redirectError(file);
                        }
                    } else {
                        processBuilder.redirectError(
                                ProcessBuilder.Redirect.INHERIT
                        );
                    }

                    Process process = processBuilder.start();
                    process.waitFor();
                }
            } finally {
                if (stdoutFile != null) {
                    output.close();
                }

                if (stderrFile != null) {
                    error.close();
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
            } else if (ch == '2'
                    && i + 2 < input.length()
                    && input.charAt(i + 1) == '>'
                    && input.charAt(i + 2) == '>') {
                addCurrentPart(parts, current, argumentStarted);
                parts.add("2>>");
                argumentStarted = false;
                i += 2;
            } else if (ch == '1'
                    && i + 2 < input.length()
                    && input.charAt(i + 1) == '>'
                    && input.charAt(i + 2) == '>') {
                addCurrentPart(parts, current, argumentStarted);
                parts.add("1>>");
                argumentStarted = false;
                i += 2;
            } else if (ch == '2'
                    && i + 1 < input.length()
                    && input.charAt(i + 1) == '>') {
                addCurrentPart(parts, current, argumentStarted);
                parts.add("2>");
                argumentStarted = false;
                i++;
            } else if (ch == '1'
                    && i + 1 < input.length()
                    && input.charAt(i + 1) == '>') {
                addCurrentPart(parts, current, argumentStarted);
                parts.add("1>");
                argumentStarted = false;
                i++;
            } else if (ch == '>'
                    && i + 1 < input.length()
                    && input.charAt(i + 1) == '>') {
                addCurrentPart(parts, current, argumentStarted);
                parts.add(">>");
                argumentStarted = false;
                i++;
            } else if (ch == '>') {
                addCurrentPart(parts, current, argumentStarted);
                parts.add(">");
                argumentStarted = false;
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

    private static void addCurrentPart(
            List<String> parts,
            StringBuilder current,
            boolean argumentStarted
    ) {
        if (argumentStarted) {
            parts.add(current.toString());
            current.setLength(0);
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