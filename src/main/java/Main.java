import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class Main {

    private static final Set<String> BUILTINS =
            new HashSet<>(Arrays.asList("exit", "echo", "type", "pwd"));

    public static void main(String[] args) throws Exception {

        if (args.length > 0 && args[0].equals("--builtin")) {
            List<String> builtinArguments =
                    new ArrayList<>(Arrays.asList(args).subList(1, args.length));

            executeBuiltin(builtinArguments);
            return;
        }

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

            List<String> pipelineParts = splitPipeline(input);

            if (pipelineParts.size() > 1) {
                executePipeline(pipelineParts);
            } else {
                List<String> commandParts = tokenize(input);

                if (!commandParts.isEmpty()) {
                    executeSingleCommand(commandParts);
                }
            }
        }
    }

    private static void executeSingleCommand(List<String> parts)
            throws Exception {

        if (executeBuiltin(parts)) {
            return;
        }

        String command = parts.get(0);
        String executablePath = findExecutable(command);

        if (executablePath == null) {
            System.out.println(command + ": command not found");
            return;
        }

        parts.set(0, executablePath);

        ProcessBuilder processBuilder = new ProcessBuilder(parts);
        processBuilder.inheritIO();

        Process process = processBuilder.start();
        process.waitFor();
    }

    private static boolean executeBuiltin(List<String> parts) {

        if (parts.isEmpty()) {
            return false;
        }

        String command = parts.get(0);

        if (!BUILTINS.contains(command)) {
            return false;
        }

        if (command.equals("exit")) {
            int exitCode = 0;

            if (parts.size() > 1) {
                try {
                    exitCode = Integer.parseInt(parts.get(1));
                } catch (NumberFormatException ignored) {
                }
            }

            System.exit(exitCode);
        }

        if (command.equals("echo")) {
            if (parts.size() > 1) {
                System.out.println(
                        String.join(" ", parts.subList(1, parts.size()))
                );
            } else {
                System.out.println();
            }

            return true;
        }

        if (command.equals("pwd")) {
            System.out.println(
                    Paths.get("").toAbsolutePath().normalize()
            );

            return true;
        }

        if (command.equals("type")) {
            if (parts.size() < 2) {
                return true;
            }

            String target = parts.get(1);

            if (BUILTINS.contains(target)) {
                System.out.println(target + " is a shell builtin");
            } else {
                String executablePath = findExecutable(target);

                if (executablePath == null) {
                    System.out.println(target + ": not found");
                } else {
                    System.out.println(target + " is " + executablePath);
                }
            }

            return true;
        }

        return true;
    }

    private static void executePipeline(List<String> pipelineParts)
            throws Exception {

        List<ProcessBuilder> processBuilders = new ArrayList<>();

        for (String pipelinePart : pipelineParts) {
            List<String> commandParts = tokenize(pipelinePart);

            if (commandParts.isEmpty()) {
                return;
            }

            String command = commandParts.get(0);
            ProcessBuilder processBuilder;

            if (BUILTINS.contains(command)) {
                processBuilder = createBuiltinProcess(commandParts);
            } else {
                String executablePath = findExecutable(command);

                if (executablePath == null) {
                    System.out.println(command + ": command not found");
                    return;
                }

                commandParts.set(0, executablePath);
                processBuilder = new ProcessBuilder(commandParts);
            }

            processBuilder.redirectError(
                    ProcessBuilder.Redirect.INHERIT
            );

            processBuilders.add(processBuilder);
        }

        processBuilders.get(0).redirectInput(
                ProcessBuilder.Redirect.INHERIT
        );

        processBuilders.get(processBuilders.size() - 1).redirectOutput(
                ProcessBuilder.Redirect.INHERIT
        );

        List<Process> processes =
                ProcessBuilder.startPipeline(processBuilders);

        for (Process process : processes) {
            process.waitFor();
        }
    }

    private static ProcessBuilder createBuiltinProcess(
            List<String> commandParts) {

        String javaExecutable = Paths.get(
                System.getProperty("java.home"),
                "bin",
                "java"
        ).toString();

        String classPath = System.getProperty("java.class.path");

        List<String> processCommand = new ArrayList<>();

        processCommand.add(javaExecutable);
        processCommand.add("-cp");
        processCommand.add(classPath);
        processCommand.add(Main.class.getName());
        processCommand.add("--builtin");
        processCommand.addAll(commandParts);

        return new ProcessBuilder(processCommand);
    }

    private static List<String> splitPipeline(String input) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean singleQuote = false;
        boolean doubleQuote = false;
        boolean escaped = false;

        for (int i = 0; i < input.length(); i++) {
            char character = input.charAt(i);

            if (escaped) {
                current.append(character);
                escaped = false;
                continue;
            }

            if (character == '\\' && !singleQuote) {
                current.append(character);
                escaped = true;
                continue;
            }

            if (character == '\'' && !doubleQuote) {
                singleQuote = !singleQuote;
                current.append(character);
                continue;
            }

            if (character == '"' && !singleQuote) {
                doubleQuote = !doubleQuote;
                current.append(character);
                continue;
            }

            if (character == '|' && !singleQuote && !doubleQuote) {
                parts.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(character);
            }
        }

        parts.add(current.toString().trim());

        return parts;
    }

    private static List<String> tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean singleQuote = false;
        boolean doubleQuote = false;
        boolean tokenStarted = false;

        for (int i = 0; i < input.length(); i++) {
            char character = input.charAt(i);

            if (singleQuote) {
                if (character == '\'') {
                    singleQuote = false;
                } else {
                    current.append(character);
                }

                tokenStarted = true;
                continue;
            }

            if (doubleQuote) {
                if (character == '"') {
                    doubleQuote = false;
                } else if (character == '\\' && i + 1 < input.length()) {
                    char nextCharacter = input.charAt(i + 1);

                    if (nextCharacter == '"'
                            || nextCharacter == '\\'
                            || nextCharacter == '$'
                            || nextCharacter == '`') {

                        current.append(nextCharacter);
                        i++;
                    } else {
                        current.append(character);
                    }
                } else {
                    current.append(character);
                }

                tokenStarted = true;
                continue;
            }

            if (character == '\'') {
                singleQuote = true;
                tokenStarted = true;
            } else if (character == '"') {
                doubleQuote = true;
                tokenStarted = true;
            } else if (character == '\\' && i + 1 < input.length()) {
                current.append(input.charAt(i + 1));
                i++;
                tokenStarted = true;
            } else if (Character.isWhitespace(character)) {
                if (tokenStarted) {
                    tokens.add(current.toString());
                    current.setLength(0);
                    tokenStarted = false;
                }
            } else {
                current.append(character);
                tokenStarted = true;
            }
        }

        if (tokenStarted) {
            tokens.add(current.toString());
        }

        return tokens;
    }

    private static String findExecutable(String command) {

        if (command.contains(File.separator)) {
            Path commandPath = Paths.get(command);

            if (Files.isRegularFile(commandPath)
                    && Files.isExecutable(commandPath)) {

                return commandPath
                        .toAbsolutePath()
                        .normalize()
                        .toString();
            }

            return null;
        }

        String pathVariable = System.getenv("PATH");

        if (pathVariable == null || pathVariable.isEmpty()) {
            return null;
        }

        String[] directories =
                pathVariable.split(File.pathSeparator);

        for (String directory : directories) {
            Path executablePath = Paths.get(directory, command);

            if (Files.isRegularFile(executablePath)
                    && Files.isExecutable(executablePath)) {

                return executablePath
                        .toAbsolutePath()
                        .normalize()
                        .toString();
            }
        }

        return null;
    }
}