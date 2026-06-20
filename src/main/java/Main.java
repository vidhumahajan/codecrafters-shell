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

            String input = scanner.nextLine();

            if (input.trim().isEmpty()) {
                continue;
            }

            List<String> tokens = tokenize(input);
            if (tokens.isEmpty()) {
                continue;
            }

            List<List<String>> stages = splitPipeline(tokens);

            if (stages.size() > 1) {
                runPipeline(stages);
                continue;
            }

            List<String> parts = stages.get(0);
            String command = parts.get(0);

            if (command.equals("exit")) {
                break;
            } else if (command.equals("pwd")) {
                System.out.println(Paths.get("").toAbsolutePath().toString());
            } else if (command.equals("echo")) {
                System.out.println(String.join(" ", parts.subList(1, parts.size())));
            } else if (command.equals("type")) {
                if (parts.size() < 2) continue;
                String target = parts.get(1);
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

    // Tokenizes input, handling single quotes, double quotes, backslash
    // escapes, and treats "|" as its own token when unquoted.
    private static List<String> tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean hasToken = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (inSingleQuotes) {
                if (c == '\'') {
                    inSingleQuotes = false;
                } else {
                    current.append(c);
                }
                continue;
            }

            if (inDoubleQuotes) {
                if (c == '"') {
                    inDoubleQuotes = false;
                } else if (c == '\\' && i + 1 < input.length()
                        && "\\$\"`".indexOf(input.charAt(i + 1)) != -1) {
                    current.append(input.charAt(i + 1));
                    i++;
                } else {
                    current.append(c);
                }
                continue;
            }

            if (c == '\'') {
                inSingleQuotes = true;
                hasToken = true;
            } else if (c == '"') {
                inDoubleQuotes = true;
                hasToken = true;
            } else if (c == '\\' && i + 1 < input.length()) {
                current.append(input.charAt(i + 1));
                i++;
                hasToken = true;
            } else if (Character.isWhitespace(c)) {
                if (hasToken) {
                    tokens.add(current.toString());
                    current.setLength(0);
                    hasToken = false;
                }
            } else if (c == '|') {
                if (hasToken) {
                    tokens.add(current.toString());
                    current.setLength(0);
                    hasToken = false;
                }
                tokens.add("|");
            } else {
                current.append(c);
                hasToken = true;
            }
        }

        if (hasToken) {
            tokens.add(current.toString());
        }

        return tokens;
    }

    // Splits a flat token list into pipeline stages on "|" tokens
    private static List<List<String>> splitPipeline(List<String> tokens) {
        List<List<String>> stages = new ArrayList<>();
        List<String> current = new ArrayList<>();

        for (String token : tokens) {
            if (token.equals("|")) {
                stages.add(current);
                current = new ArrayList<>();
            } else {
                current.add(token);
            }
        }
        stages.add(current);
        return stages;
    }

    private static void runExternal(List<String> parts) {
        try {
            ProcessBuilder pb = new ProcessBuilder(parts);
            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            Process process = pb.start();
            process.waitFor();
        } catch (IOException e) {
            System.out.println(parts.get(0) + ": command not found");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void runPipeline(List<List<String>> stages) {
        List<ProcessBuilder> builders = new ArrayList<>();

        try {
            for (List<String> stage : stages) {
                builders.add(new ProcessBuilder(stage));
            }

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