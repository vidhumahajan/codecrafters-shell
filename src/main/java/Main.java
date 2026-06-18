import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Main {
    private static final List<String> history = new ArrayList<>();
    private static final Map<Integer, BackgroundJob> backgroundJobs = new HashMap<>();

    private static Path currentDirectory =
            Paths.get(System.getProperty("user.dir"))
                    .toAbsolutePath()
                    .normalize();

    private static class ParsedInput {
        private final List<List<String>> pipeline;
        private final boolean background;
        private final String commandLine;

        private ParsedInput(
                List<List<String>> pipeline,
                boolean background,
                String commandLine
        ) {
            this.pipeline = pipeline;
            this.background = background;
            this.commandLine = commandLine;
        }
    }

    private static class BackgroundJob {
        private final List<Process> processes;
        private final String commandLine;

        private BackgroundJob(
                List<Process> processes,
                String commandLine
        ) {
            this.processes = processes;
            this.commandLine = commandLine;
        }

        private boolean isAlive() {
            for (Process process : processes) {
                if (process.isAlive()) {
                    return true;
                }
            }

            return false;
        }
    }

    public static void main(String[] args) throws Exception {
        BufferedReader reader =
                new BufferedReader(new InputStreamReader(System.in));

        while (true) {
            printCompletedJobs();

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

            ParsedInput parsedInput = parseInput(input);

            if (parsedInput.pipeline.isEmpty()) {
                continue;
            }

            if (parsedInput.background) {
                executeBackgroundPipeline(
                        parsedInput.pipeline,
                        parsedInput.commandLine
                );
            } else if (parsedInput.pipeline.size() == 1) {
                boolean shouldExit =
                        executeSingleCommand(parsedInput.pipeline.get(0));

                if (shouldExit) {
                    break;
                }
            } else {
                executePipeline(parsedInput.pipeline);
            }
        }
    }

    private static boolean executeSingleCommand(
            List<String> commandParts
    ) {
        if (commandParts.isEmpty()) {
            return false;
        }

        String command = commandParts.get(0);

        switch (command) {
            case "exit":
                return true;

            case "echo":
                handleEcho(commandParts);
                break;

            case "pwd":
                System.out.println(currentDirectory);
                break;

            case "cd":
                handleCd(commandParts);
                break;

            case "type":
                handleType(commandParts);
                break;

            case "history":
                handleHistory(commandParts);
                break;

            case "jobs":
                handleJobs();
                break;

            default:
                executeExternalCommand(commandParts);
                break;
        }

        return false;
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

    private static void handleHistory(
            List<String> commandParts
    ) {
        if (commandParts.size() >= 3
                && commandParts.get(1).equals("-r")) {
            readHistoryFromFile(commandParts.get(2));
            return;
        }

        int count = getHistoryCount(commandParts);
        int startIndex = Math.max(0, history.size() - count);

        for (int i = startIndex; i < history.size(); i++) {
            System.out.printf(
                    "%5d  %s%n",
                    i + 1,
                    history.get(i)
            );
        }
    }

    private static void readHistoryFromFile(String fileName) {
        try {
            Path filePath = Paths.get(fileName);

            if (!filePath.isAbsolute()) {
                filePath = currentDirectory.resolve(filePath);
            }

            List<String> lines = Files.readAllLines(
                    filePath.toAbsolutePath().normalize()
            );

            for (String line : lines) {
                if (!line.trim().isEmpty()) {
                    history.add(line);
                }
            }
        } catch (Exception exception) {
            System.out.println(
                    "history: " + fileName + ": No such file or directory"
            );
        }
    }

    private static int getHistoryCount(
            List<String> commandParts
    ) {
        int count = history.size();

        if (commandParts.size() > 1) {
            try {
                count = Integer.parseInt(commandParts.get(1));
            } catch (NumberFormatException ignored) {
                count = history.size();
            }
        }

        if (count < 0) {
            count = 0;
        }

        return count;
    }

    private static void executePipeline(
            List<List<String>> pipeline
    ) {
        List<ProcessBuilder> builders =
                createProcessBuilders(pipeline);

        if (builders == null || builders.isEmpty()) {
            return;
        }

        try {
            List<Process> processes =
                    ProcessBuilder.startPipeline(builders);

            if (processes.isEmpty()) {
                return;
            }

            processes.get(0).getOutputStream().close();

            Process lastProcess =
                    processes.get(processes.size() - 1);

            Thread outputThread = new Thread(() -> {
                try {
                    lastProcess
                            .getInputStream()
                            .transferTo(System.out);

                    System.out.flush();
                } catch (Exception ignored) {
                }
            });

            outputThread.start();

            for (Process process : processes) {
                process.waitFor();
            }

            outputThread.join();
        } catch (Exception exception) {
            String message = exception.getMessage();

            if (message != null && !message.isEmpty()) {
                System.out.println(message);
            }
        }
    }

    private static void executeBackgroundPipeline(
            List<List<String>> pipeline,
            String commandLine
    ) {
        List<ProcessBuilder> builders =
                createProcessBuilders(pipeline);

        if (builders == null || builders.isEmpty()) {
            return;
        }

        try {
            List<Process> processes;

            if (builders.size() == 1) {
                processes = new ArrayList<>();
                processes.add(builders.get(0).start());
            } else {
                processes =
                        ProcessBuilder.startPipeline(builders);
            }

            if (processes.isEmpty()) {
                return;
            }

            processes.get(0).getOutputStream().close();

            int jobNumber = getAvailableJobNumber();

            backgroundJobs.put(
                    jobNumber,
                    new BackgroundJob(processes, commandLine)
            );

            System.out.println(
                    "[" + jobNumber + "] "
                            + processes.get(0).pid()
            );

            System.out.flush();

            Process lastProcess =
                    processes.get(processes.size() - 1);

            Thread outputThread = new Thread(() -> {
                try {
                    lastProcess
                            .getInputStream()
                            .transferTo(System.out);

                    System.out.flush();
                } catch (Exception ignored) {
                }
            });

            outputThread.setDaemon(true);
            outputThread.start();
        } catch (Exception exception) {
            String message = exception.getMessage();

            if (message != null && !message.isEmpty()) {
                System.out.println(message);
            }
        }
    }

    private static List<ProcessBuilder> createProcessBuilders(
            List<List<String>> pipeline
    ) {
        List<ProcessBuilder> builders = new ArrayList<>();

        for (List<String> commandParts : pipeline) {
            if (commandParts.isEmpty()) {
                return null;
            }

            List<String> preparedCommand =
                    preparePipelineCommand(commandParts);

            if (preparedCommand == null) {
                System.out.println(
                        commandParts.get(0) + ": command not found"
                );

                return null;
            }

            ProcessBuilder builder =
                    new ProcessBuilder(preparedCommand);

            builder.directory(currentDirectory.toFile());
            builder.redirectError(
                    ProcessBuilder.Redirect.INHERIT
            );

            builders.add(builder);
        }

        return builders;
    }

    private static List<String> preparePipelineCommand(
            List<String> commandParts
    ) {
        String command = commandParts.get(0);

        switch (command) {
            case "echo":
                return prepareEchoCommand(commandParts);

            case "pwd":
                return List.of(
                        "/bin/sh",
                        "-c",
                        "printf '%s\\n' "
                                + shellQuote(currentDirectory.toString())
                );

            case "type":
                return prepareTypeCommand(commandParts);

            case "history":
                return prepareHistoryCommand(commandParts);

            case "jobs":
                return prepareJobsCommand();

            case "exit":
                return List.of(
                        "/bin/sh",
                        "-c",
                        "exit 0"
                );

            case "cd":
                return List.of(
                        "/bin/sh",
                        "-c",
                        "true"
                );

            default:
                String executablePath =
                        findExecutable(command);

                if (executablePath == null) {
                    return null;
                }

                List<String> result =
                        new ArrayList<>(commandParts);

                result.set(0, executablePath);

                return result;
        }
    }

    private static List<String> prepareEchoCommand(
            List<String> commandParts
    ) {
        String output = "";

        if (commandParts.size() > 1) {
            output = String.join(
                    " ",
                    commandParts.subList(1, commandParts.size())
            );
        }

        return List.of(
                "/bin/sh",
                "-c",
                "printf '%s\\n' " + shellQuote(output)
        );
    }

    private static List<String> prepareTypeCommand(
            List<String> commandParts
    ) {
        if (commandParts.size() < 2) {
            return List.of(
                    "/bin/sh",
                    "-c",
                    "true"
            );
        }

        String target = commandParts.get(1);
        String output;

        if (isBuiltin(target)) {
            output = target + " is a shell builtin";
        } else {
            String executablePath =
                    findExecutable(target);

            if (executablePath != null) {
                output = target + " is " + executablePath;
            } else {
                output = target + ": not found";
            }
        }

        return List.of(
                "/bin/sh",
                "-c",
                "printf '%s\\n' " + shellQuote(output)
        );
    }

    private static List<String> prepareHistoryCommand(
            List<String> commandParts
    ) {
        if (commandParts.size() >= 3
                && commandParts.get(1).equals("-r")) {
            readHistoryFromFile(commandParts.get(2));

            return List.of(
                    "/bin/sh",
                    "-c",
                    "true"
            );
        }

        int count = getHistoryCount(commandParts);
        int startIndex = Math.max(0, history.size() - count);
        StringBuilder output = new StringBuilder();

        for (int i = startIndex; i < history.size(); i++) {
            output.append(
                    String.format(
                            "%5d  %s%n",
                            i + 1,
                            history.get(i)
                    )
            );
        }

        return List.of(
                "/bin/sh",
                "-c",
                "printf '%s' "
                        + shellQuote(output.toString())
        );
    }

    private static List<String> prepareJobsCommand() {
        List<Integer> activeJobs = getActiveJobNumbers();
        StringBuilder output = new StringBuilder();

        for (int i = 0; i < activeJobs.size(); i++) {
            int number = activeJobs.get(i);
            BackgroundJob job =
                    backgroundJobs.get(number);

            output.append("[")
                    .append(number)
                    .append("]")
                    .append(getJobMarker(activeJobs, i))
                    .append("  Running                 ")
                    .append(job.commandLine)
                    .append(" &")
                    .append("\n");
        }

        return List.of(
                "/bin/sh",
                "-c",
                "printf '%s' "
                        + shellQuote(output.toString())
        );
    }

    private static void executeExternalCommand(
            List<String> commandParts
    ) {
        String command = commandParts.get(0);
        String executablePath =
                findExecutable(command);

        if (executablePath == null) {
            System.out.println(
                    command + ": command not found"
            );

            return;
        }

        try {
            List<String> processCommand =
                    new ArrayList<>(commandParts);

            processCommand.set(0, executablePath);

            ProcessBuilder builder =
                    new ProcessBuilder(processCommand);

            builder.directory(currentDirectory.toFile());
            builder.inheritIO();

            Process process = builder.start();
            process.waitFor();
        } catch (Exception exception) {
            System.out.println(
                    command + ": command not found"
            );
        }
    }

    private static void handleJobs() {
        List<Integer> activeJobs = getActiveJobNumbers();

        for (int i = 0; i < activeJobs.size(); i++) {
            int number = activeJobs.get(i);
            BackgroundJob job =
                    backgroundJobs.get(number);

            System.out.println(
                    "[" + number + "]"
                            + getJobMarker(activeJobs, i)
                            + "  Running                 "
                            + job.commandLine
                            + " &"
            );
        }
    }

    private static List<Integer> getActiveJobNumbers() {
        List<Integer> activeJobs = new ArrayList<>();

        for (Map.Entry<Integer, BackgroundJob> entry
                : backgroundJobs.entrySet()) {
            if (entry.getValue().isAlive()) {
                activeJobs.add(entry.getKey());
            }
        }

        activeJobs.sort(Integer::compareTo);

        return activeJobs;
    }

    private static String getJobMarker(
            List<Integer> activeJobs,
            int index
    ) {
        if (index == activeJobs.size() - 1) {
            return "+";
        }

        if (index == activeJobs.size() - 2) {
            return "-";
        }

        return " ";
    }

    private static void printCompletedJobs() {
        List<Integer> completedJobs = new ArrayList<>();
        List<Integer> allJobs =
                new ArrayList<>(backgroundJobs.keySet());

        allJobs.sort(Integer::compareTo);

        for (int number : allJobs) {
            BackgroundJob job =
                    backgroundJobs.get(number);

            if (job != null && !job.isAlive()) {
                System.out.println(
                        "[" + number
                                + "]+  Done                    "
                                + job.commandLine
                );

                completedJobs.add(number);
            }
        }

        for (int number : completedJobs) {
            backgroundJobs.remove(number);
        }

        if (!completedJobs.isEmpty()) {
            System.out.flush();
        }
    }

    private static int getAvailableJobNumber() {
        int number = 1;

        while (backgroundJobs.containsKey(number)) {
            number++;
        }

        return number;
    }

    private static void handleCd(
            List<String> commandParts
    ) {
        String directory;

        if (commandParts.size() < 2) {
            directory = System.getenv("HOME");

            if (directory == null) {
                directory =
                        System.getProperty("user.home");
            }
        } else {
            directory = commandParts.get(1);
        }

        if (directory.equals("~")) {
            String home = System.getenv("HOME");

            if (home == null) {
                home =
                        System.getProperty("user.home");
            }

            directory = home;
        } else if (directory.startsWith("~/")) {
            String home = System.getenv("HOME");

            if (home == null) {
                home =
                        System.getProperty("user.home");
            }

            directory =
                    home + directory.substring(1);
        }

        Path targetPath = Paths.get(directory);

        if (!targetPath.isAbsolute()) {
            targetPath =
                    currentDirectory.resolve(targetPath);
        }

        targetPath =
                targetPath.toAbsolutePath().normalize();

        if (Files.isDirectory(targetPath)) {
            currentDirectory = targetPath;
        } else {
            System.out.println(
                    "cd: " + directory
                            + ": No such file or directory"
            );
        }
    }

    private static void handleType(
            List<String> commandParts
    ) {
        if (commandParts.size() < 2) {
            return;
        }

        String target = commandParts.get(1);

        if (isBuiltin(target)) {
            System.out.println(
                    target + " is a shell builtin"
            );

            return;
        }

        String executablePath =
                findExecutable(target);

        if (executablePath != null) {
            System.out.println(
                    target + " is " + executablePath
            );
        } else {
            System.out.println(
                    target + ": not found"
            );
        }
    }

    private static boolean isBuiltin(String command) {
        return command.equals("exit")
                || command.equals("echo")
                || command.equals("type")
                || command.equals("pwd")
                || command.equals("cd")
                || command.equals("history")
                || command.equals("jobs");
    }

    private static String findExecutable(
            String command
    ) {
        if (command.contains("/")) {
            Path executable = Paths.get(command);

            if (!executable.isAbsolute()) {
                executable =
                        currentDirectory.resolve(executable);
            }

            executable =
                    executable.toAbsolutePath().normalize();

            if (Files.isRegularFile(executable)
                    && Files.isExecutable(executable)) {
                return executable.toString();
            }

            return null;
        }

        String pathVariable = System.getenv("PATH");

        if (pathVariable == null) {
            return null;
        }

        String[] directories =
                pathVariable.split(File.pathSeparator);

        for (String directory : directories) {
            Path executable =
                    Paths.get(directory, command);

            if (Files.isRegularFile(executable)
                    && Files.isExecutable(executable)) {
                return executable.toString();
            }
        }

        return null;
    }

    private static ParsedInput parseInput(
            String input
    ) {
        int lastIndex = input.length() - 1;

        while (lastIndex >= 0
                && Character.isWhitespace(
                        input.charAt(lastIndex)
                )) {
            lastIndex--;
        }

        boolean background = false;
        String commandLine = input.trim();

        if (lastIndex >= 0
                && input.charAt(lastIndex) == '&'
                && isOutsideQuotes(input, lastIndex)) {
            background = true;

            input = input
                    .substring(0, lastIndex)
                    .trim();

            commandLine = input;
        }

        return new ParsedInput(
                parsePipeline(input),
                background,
                commandLine
        );
    }

    private static boolean isOutsideQuotes(
            String input,
            int targetIndex
    ) {
        boolean insideSingleQuotes = false;
        boolean insideDoubleQuotes = false;
        boolean escaping = false;

        for (int i = 0; i < targetIndex; i++) {
            char character = input.charAt(i);

            if (escaping) {
                escaping = false;
                continue;
            }

            if (character == '\\'
                    && !insideSingleQuotes) {
                escaping = true;
                continue;
            }

            if (character == '\''
                    && !insideDoubleQuotes) {
                insideSingleQuotes =
                        !insideSingleQuotes;
            } else if (character == '"'
                    && !insideSingleQuotes) {
                insideDoubleQuotes =
                        !insideDoubleQuotes;
            }
        }

        return !insideSingleQuotes
                && !insideDoubleQuotes;
    }

    private static String shellQuote(String value) {
        return "'"
                + value.replace("'", "'\"'\"'")
                + "'";
    }

    private static List<List<String>> parsePipeline(
            String input
    ) {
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

            if (character == '\\'
                    && !insideSingleQuotes) {
                if (insideDoubleQuotes
                        && i + 1 < input.length()) {
                    char nextCharacter =
                            input.charAt(i + 1);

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

            if (character == '\''
                    && !insideDoubleQuotes) {
                insideSingleQuotes =
                        !insideSingleQuotes;

                tokenStarted = true;
                continue;
            }

            if (character == '"'
                    && !insideSingleQuotes) {
                insideDoubleQuotes =
                        !insideDoubleQuotes;

                tokenStarted = true;
                continue;
            }

            if (character == '|'
                    && !insideSingleQuotes
                    && !insideDoubleQuotes) {
                if (tokenStarted) {
                    currentCommand.add(
                            currentToken.toString()
                    );

                    currentToken.setLength(0);
                    tokenStarted = false;
                }

                if (!currentCommand.isEmpty()) {
                    pipeline.add(currentCommand);
                    currentCommand =
                            new ArrayList<>();
                }

                continue;
            }

            if (Character.isWhitespace(character)
                    && !insideSingleQuotes
                    && !insideDoubleQuotes) {
                if (tokenStarted) {
                    currentCommand.add(
                            currentToken.toString()
                    );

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
            currentCommand.add(
                    currentToken.toString()
            );
        }

        if (!currentCommand.isEmpty()) {
            pipeline.add(currentCommand);
        }

        return pipeline;
    }
}