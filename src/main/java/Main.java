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
    private static Path currentDirectory = Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize();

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

            List<List<String>> pipeline = parsePipeline(input);

            if (pipeline.isEmpty()) {
                continue;
            }

            if (pipeline.size() == 1) {
                boolean shouldExit = executeSingleCommand(pipeline.get(0));

                if (shouldExit) {
                    break;
                }
            } else {
                executePipeline(pipeline);
            }
        }
    }

    private static boolean executeSingleCommand(List<String> commandParts) {
        if (commandParts.isEmpty()) {
            return false;
        }

        String command = commandParts.get(0);

        switch (command) {
            case "exit":
                return true;

            case "echo":
                if (commandParts.size() > 1) {
                    System.out.println(String.join(" ", commandParts.subList(1, commandParts.size())));
                } else {
                    System.out.println();
                }
                break;

            case "pwd":
                System.out.println(currentDirectory);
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

        return false;
    }

    private static void executePipeline(List<List<String>> pipeline) {
        List<ProcessBuilder> processBuilders = new ArrayList<>();

        for (List<String> commandParts : pipeline) {
            if (commandParts.isEmpty()) {
                return;
            }

            List<String> processCommand = preparePipelineCommand(commandParts);

            if (processCommand == null) {
                System.out.println(commandParts.get(0) + ": command not found");
                return;
            }

            ProcessBuilder processBuilder = new ProcessBuilder(processCommand);
            processBuilder.directory(currentDirectory.toFile());
            processBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);
            processBuilders.add(processBuilder);
        }

        try {
            List<Process> processes = ProcessBuilder.startPipeline(processBuilders);

            if (!processes.isEmpty()) {
                Process firstProcess = processes.get(0);
                Process lastProcess = processes.get(processes.size() - 1);

                Thread inputThread = new Thread(() -> {
                    try {
                        System.in.transferTo(firstProcess.getOutputStream());
                        firstProcess.getOutputStream().close();
                    } catch (Exception ignored) {
                    }
                });

                Thread outputThread = new Thread(() -> {
                    try {
                        lastProcess.getInputStream().transferTo(System.out);
                    } catch (Exception ignored) {
                    }
                });

                inputThread.setDaemon(true);
                outputThread.start();

                for (Process process : processes) {
                    process.waitFor();
                }

                outputThread.join();
            }
        } catch (Exception e) {
            System.out.println(pipeline.get(0).get(0) + ": command not found");
        }
    }

    private static List<String> preparePipelineCommand(List<String> commandParts) {
        String command = commandParts.get(0);

        if (command.equals("echo")) {
            List<String> result = new ArrayList<>();
            result.add("/bin/echo");

            if (commandParts.size() > 1) {
                result.addAll(commandParts.subList(1, commandParts.size()));
            }

            return result;
        }

        if (command.equals("pwd")) {
            List<String> result = new ArrayList<>();
            result.add("/bin/pwd");
            return result;
        }

        String executablePath = findExecutable(command);

        if (executablePath == null) {
            return null;
        }

        List<String> result = new ArrayList<>(commandParts);
        result.set(0, executablePath);
        return result;
    }

    private static void handleHistory(List<String> commandParts) {
        int count = history.size();

        if (commandParts.size() > 1) {
            try {
                count = Integer.parseInt(commandParts.get(1));

                if (count < 0) {
                    count = 0;
                }
            } catch (NumberFormatException ignored) {
            }
        }

        int startIndex = Math.max(0, history.size() - count);

        for (int i = startIndex; i < history.size(); i++) {
            System.out.printf("%5d  %s%n", i + 1, history.get(i));
        }
    }

    private static void changeDirectory(List<String> commandParts) {
        if (commandParts.size() < 2) {
            String home = System.getenv("HOME");

            if (home != null) {
                currentDirectory = Paths.get(home).toAbsolutePath().normalize();
            }

            return;
        }

        String directory = commandParts.get(1);

        if (directory.equals("~")) {
            String home = System.getenv("HOME");

            if (home != null) {
                directory = home;
            }
        }

        Path targetPath = Paths.get(directory);

        if (!targetPath.isAbsolute()) {
            targetPath = currentDirectory.resolve(targetPath);
        }

        targetPath = targetPath.normalize();

        if (Files.isDirectory(targetPath)) {
            currentDirectory = targetPath.toAbsolutePath();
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
        if (command.contains("/")) {
            Path path = Paths.get(command);

            if (!path.isAbsolute()) {
                path = currentDirectory.resolve(path);
            }

            path = path.normalize();

            if (Files.isRegularFile(path) && Files.isExecutable(path)) {
                return path.toString();
            }

            return null;
        }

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
            processBuilder.directory(currentDirectory.toFile());
            processBuilder.inheritIO();

            Process process = processBuilder.start();
            process.waitFor();
        } catch (Exception e) {
            System.out.println(command + ": command not found");
        }
    }

    private static List<List<String>> parsePipeline(String input) {
        List<List<String>> pipeline = new ArrayList<>();
        List<String> currentCommand = new ArrayList<>();
        StringBuilder currentToken = new StringBuilder();

        boolean insideSingleQuotes = false;
        boolean insideDoubleQuotes = false;
        boolean escaping = false;
        boolean tokenStarted = false;

        for (int i = 0; i < input.length(); i++) {
            char character = input.charAt(i);

            if (escaping) {
                currentToken.append(character);
                tokenStarted = true;
                escaping = false;
                continue;
            }

            if (character == '\\' && !insideSingleQuotes) {
                if (insideDoubleQuotes && i + 1 < input.length()) {
                    char nextCharacter = input.charAt(i + 1);

                    if (nextCharacter == '\\'
                            || nextCharacter == '"'
                            || nextCharacter == '$'
                            || nextCharacter == '`') {
                        escaping = true;
                    } else {
                        currentToken.append(character);
                        tokenStarted = true;
                    }
                } else {
                    escaping = true;
                }

                continue;
            }

            if (character == '\'' && !insideDoubleQuotes) {
                insideSingleQuotes = !insideSingleQuotes;
                tokenStarted = true;
                continue;
            }

            if (character == '"' && !insideSingleQuotes) {
                insideDoubleQuotes = !insideDoubleQuotes;
                tokenStarted = true;
                continue;
            }

            if (character == '|' && !insideSingleQuotes && !insideDoubleQuotes) {
                if (tokenStarted) {
                    currentCommand.add(currentToken.toString());
                    currentToken.setLength(0);
                    tokenStarted = false;
                }

                if (!currentCommand.isEmpty()) {
                    pipeline.add(currentCommand);
                    currentCommand = new ArrayList<>();
                }

                continue;
            }

            if (Character.isWhitespace(character) && !insideSingleQuotes && !insideDoubleQuotes) {
                if (tokenStarted) {
                    currentCommand.add(currentToken.toString());
                    currentToken.setLength(0);
                    tokenStarted = false;
                }

                continue;
            }

            currentToken.append(character);
            tokenStarted = true;
        }

        if (escaping) {
            currentToken.append('\\');
            tokenStarted = true;
        }

        if (tokenStarted) {
            currentCommand.add(currentToken.toString());
        }

        if (!currentCommand.isEmpty()) {
            pipeline.add(currentCommand);
        }

        return pipeline;
    }
}