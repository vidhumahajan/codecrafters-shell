import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

public class Main {
    private static final Set<String> BUILTINS = Set.of(
            "echo",
            "exit",
            "type",
            "complete",
            "jobs",
            "history"
    );

    private static final Map<String, String> COMPLETIONS =
            new HashMap<>();

    private static final List<Job> JOBS =
            new ArrayList<>();

    private static final List<String> HISTORY =
            new ArrayList<>();

    private static class Job {
        private final int id;
        private final Process process;
        private final String command;

        private Job(int id, Process process, String command) {
            this.id = id;
            this.process = process;
            this.command = command;
        }
    }

    private static class RedirectionInfo {
        private final List<String> commandParts =
                new ArrayList<>();

        private String stdoutFile;
        private String stderrFile;
        private boolean appendStdout;
        private boolean appendStderr;
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0
                && args[0].equals("--pipeline-builtin")) {
            runPipelineBuiltin(args);
            return;
        }

        enableRawMode();

        try {
            while (true) {
                String input = readInput();

                if (input == null) {
                    break;
                }

                if (input.isBlank()) {
                    continue;
                }

                HISTORY.add(input);

                List<String> parts = parseInput(input);

                if (parts.isEmpty()) {
                    continue;
                }

                boolean background = false;

                if (parts.get(parts.size() - 1).equals("&")) {
                    background = true;
                    parts.remove(parts.size() - 1);
                }

                if (parts.isEmpty()) {
                    continue;
                }

                if (parts.contains("|")) {
                    List<List<String>> pipelineCommands =
                            splitPipeline(parts);

                    if (!pipelineCommands.isEmpty()) {
                        runPipeline(pipelineCommands);
                    }

                    continue;
                }

                RedirectionInfo info =
                        extractRedirections(parts);

                if (info.commandParts.isEmpty()) {
                    continue;
                }

                String command =
                        info.commandParts.get(0);

                if (command.equals("exit")) {
                    break;
                }

                PrintStream output = System.out;
                PrintStream error = System.err;

                if (info.stdoutFile != null) {
                    output = new PrintStream(
                            new FileOutputStream(
                                    info.stdoutFile,
                                    info.appendStdout
                            )
                    );
                }

                if (info.stderrFile != null) {
                    error = new PrintStream(
                            new FileOutputStream(
                                    info.stderrFile,
                                    info.appendStderr
                            )
                    );
                }

                try {
                    switch (command) {
                        case "echo" -> output.println(
                                String.join(
                                        " ",
                                        info.commandParts.subList(
                                                1,
                                                info.commandParts.size()
                                        )
                                )
                        );

                        case "type" -> handleType(
                                info.commandParts,
                                output,
                                error
                        );

                        case "complete" -> handleComplete(
                                info.commandParts,
                                output
                        );

                        case "jobs" -> printJobs(output);

                        case "history" -> printHistory(output);

                        default -> runExternalCommand(
                                info.commandParts,
                                background,
                                info,
                                error
                        );
                    }
                } finally {
                    if (info.stdoutFile != null) {
                        output.close();
                    }

                    if (info.stderrFile != null) {
                        error.close();
                    }
                }
            }
        } finally {
            disableRawMode();
        }
    }

    private static void printHistory(PrintStream output) {
        for (int i = 0; i < HISTORY.size(); i++) {
            output.printf("%5d  %s%n", i + 1, HISTORY.get(i));
        }
    }

    private static void runPipelineBuiltin(
            String[] args
    ) {
        if (args.length < 2) {
            return;
        }

        List<String> commandParts = new ArrayList<>();

        for (int i = 1; i < args.length; i++) {
            commandParts.add(args[i]);
        }

        String command = commandParts.get(0);

        switch (command) {
            case "echo" -> System.out.println(
                    String.join(
                            " ",
                            commandParts.subList(
                                    1,
                                    commandParts.size()
                            )
                    )
            );

            case "type" -> handleType(
                    commandParts,
                    System.out,
                    System.err
            );

            case "jobs" -> printJobs(System.out);

            case "history" -> printHistory(System.out);
        }
    }

    private static List<List<String>> splitPipeline(
            List<String> parts
    ) {
        List<List<String>> commands =
                new ArrayList<>();

        List<String> currentCommand =
                new ArrayList<>();

        for (String part : parts) {
            if (part.equals("|")) {
                if (currentCommand.isEmpty()) {
                    return new ArrayList<>();
                }

                commands.add(currentCommand);
                currentCommand = new ArrayList<>();
            } else {
                currentCommand.add(part);
            }
        }

        if (currentCommand.isEmpty()) {
            return new ArrayList<>();
        }

        commands.add(currentCommand);

        return commands;
    }

    private static void runPipeline(
            List<List<String>> commands
    ) throws Exception {
        List<ProcessBuilder> builders =
                new ArrayList<>();

        for (List<String> commandParts : commands) {
            ProcessBuilder builder =
                    createPipelineProcess(commandParts);

            if (builder == null) {
                return;
            }

            builder.redirectError(
                    ProcessBuilder.Redirect.INHERIT
            );

            builders.add(builder);
        }

        builders.get(0).redirectInput(
                ProcessBuilder.Redirect.INHERIT
        );

        builders.get(builders.size() - 1).redirectOutput(
                ProcessBuilder.Redirect.INHERIT
        );

        disableRawMode();

        try {
            List<Process> processes =
                    ProcessBuilder.startPipeline(builders);

            Process finalProcess =
                    processes.get(processes.size() - 1);

            finalProcess.waitFor();

            for (int i = 0;
                 i < processes.size() - 1;
                 i++) {
                Process process = processes.get(i);

                if (process.isAlive()) {
                    process.destroy();

                    if (!process.waitFor(
                            200,
                            TimeUnit.MILLISECONDS
                    )) {
                        process.destroyForcibly();
                        process.waitFor();
                    }
                } else {
                    process.waitFor();
                }
            }
        } finally {
            enableRawMode();
        }
    }

    private static ProcessBuilder createPipelineProcess(
            List<String> commandParts
    ) {
        if (commandParts.isEmpty()) {
            return null;
        }

        String command = commandParts.get(0);

        if (isPipelineBuiltin(command)) {
            List<String> javaCommand =
                    new ArrayList<>();

            String javaExecutable =
                    System.getProperty("java.home")
                            + File.separator
                            + "bin"
                            + File.separator
                            + "java";

            javaCommand.add(javaExecutable);
            javaCommand.add("-cp");
            javaCommand.add(
                    System.getProperty("java.class.path")
            );
            javaCommand.add(Main.class.getName());
            javaCommand.add("--pipeline-builtin");
            javaCommand.addAll(commandParts);

            return new ProcessBuilder(javaCommand);
        }

        if (findExecutable(command) == null) {
            System.err.println(
                    command + ": command not found"
            );

            return null;
        }

        return new ProcessBuilder(commandParts);
    }

    private static boolean isPipelineBuiltin(
            String command
    ) {
        return command.equals("echo")
                || command.equals("type")
                || command.equals("jobs")
                || command.equals("history");
    }

    private static RedirectionInfo extractRedirections(
            List<String> parts
    ) {
        RedirectionInfo info =
                new RedirectionInfo();

        for (int i = 0; i < parts.size(); i++) {
            String part = parts.get(i);

            if ((part.equals(">")
                    || part.equals("1>"))
                    && i + 1 < parts.size()) {
                info.stdoutFile = parts.get(++i);
                info.appendStdout = false;
            } else if ((part.equals(">>")
                    || part.equals("1>>"))
                    && i + 1 < parts.size()) {
                info.stdoutFile = parts.get(++i);
                info.appendStdout = true;
            } else if (part.equals("2>")
                    && i + 1 < parts.size()) {
                info.stderrFile = parts.get(++i);
                info.appendStderr = false;
            } else if (part.equals("2>>")
                    && i + 1 < parts.size()) {
                info.stderrFile = parts.get(++i);
                info.appendStderr = true;
            } else {
                info.commandParts.add(part);
            }
        }

        return info;
    }

    private static void handleType(
            List<String> commandParts,
            PrintStream output,
            PrintStream error
    ) {
        if (commandParts.size() < 2) {
            return;
        }

        String commandName =
                commandParts.get(1);

        if (BUILTINS.contains(commandName)) {
            output.println(
                    commandName + " is a shell builtin"
            );

            return;
        }

        String path =
                findExecutable(commandName);

        if (path != null) {
            output.println(
                    commandName + " is " + path
            );
        } else {
            error.println(
                    commandName + ": not found"
            );
        }
    }

    private static void handleComplete(
            List<String> commandParts,
            PrintStream output
    ) {
        if (commandParts.size() >= 4
                && commandParts.get(1).equals("-C")) {
            String scriptPath =
                    commandParts.get(2);

            String commandName =
                    commandParts.get(3);

            COMPLETIONS.put(
                    commandName,
                    scriptPath
            );

            return;
        }

        if (commandParts.size() >= 3
                && commandParts.get(1).equals("-p")) {
            String commandName =
                    commandParts.get(2);

            String scriptPath =
                    COMPLETIONS.get(commandName);

            if (scriptPath != null) {
                output.println(
                        "complete -C '"
                                + scriptPath
                                + "' "
                                + commandName
                );
            } else {
                output.println(
                        "complete: "
                                + commandName
                                + ": no completion specification"
                );
            }

            return;
        }

        if (commandParts.size() >= 3
                && commandParts.get(1).equals("-r")) {
            COMPLETIONS.remove(
                    commandParts.get(2)
            );
        }
    }

    private static void runExternalCommand(
            List<String> commandParts,
            boolean background,
            RedirectionInfo info,
            PrintStream error
    ) throws Exception {
        String command =
                commandParts.get(0);

        if (findExecutable(command) == null) {
            error.println(
                    command + ": command not found"
            );

            return;
        }

        ProcessBuilder processBuilder =
                new ProcessBuilder(commandParts);

        processBuilder.redirectInput(
                ProcessBuilder.Redirect.INHERIT
        );

        if (info.stdoutFile != null) {
            File file =
                    new File(info.stdoutFile);

            if (info.appendStdout) {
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

        if (info.stderrFile != null) {
            File file =
                    new File(info.stderrFile);

            if (info.appendStderr) {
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

        if (background) {
            Process process =
                    processBuilder.start();

            int jobId =
                    getNextAvailableJobId();

            String jobCommand =
                    String.join(
                            " ",
                            commandParts
                    );

            JOBS.add(
                    new Job(
                            jobId,
                            process,
                            jobCommand
                    )
            );

            JOBS.sort(
                    (first, second) ->
                            Integer.compare(
                                    first.id,
                                    second.id
                            )
            );

            System.out.println(
                    "["
                            + jobId
                            + "] "
                            + process.pid()
            );
        } else {
            disableRawMode();

            try {
                Process process =
                        processBuilder.start();

                process.waitFor();
            } finally {
                enableRawMode();
            }
        }
    }

    private static int getNextAvailableJobId() {
        int candidate = 1;

        while (true) {
            boolean used = false;

            for (Job job : JOBS) {
                if (job.id == candidate) {
                    used = true;
                    break;
                }
            }

            if (!used) {
                return candidate;
            }

            candidate++;
        }
    }

    private static void printJobs(
            PrintStream output
    ) {
        List<Job> snapshot =
                new ArrayList<>(JOBS);

        snapshot.sort(
                (first, second) ->
                        Integer.compare(
                                first.id,
                                second.id
                        )
        );

        for (Job job : snapshot) {
            String marker =
                    getMarker(job, snapshot);

            if (job.process.isAlive()) {
                output.println(
                        "["
                                + job.id
                                + "]"
                                + marker
                                + "  "
                                + String.format(
                                        "%-24s",
                                        "Running"
                                )
                                + job.command
                                + " &"
                );
            } else {
                output.println(
                        "["
                                + job.id
                                + "]"
                                + marker
                                + "  "
                                + String.format(
                                        "%-24s",
                                        "Done"
                                )
                                + job.command
                );
            }
        }

        removeCompletedJobs();
    }

    private static void reapCompletedJobs() {
        List<Job> snapshot =
                new ArrayList<>(JOBS);

        snapshot.sort(
                (first, second) ->
                        Integer.compare(
                                first.id,
                                second.id
                        )
        );

        for (Job job : snapshot) {
            if (!job.process.isAlive()) {
                String marker =
                        getMarker(job, snapshot);

                System.out.println(
                        "["
                                + job.id
                                + "]"
                                + marker
                                + "  "
                                + String.format(
                                        "%-24s",
                                        "Done"
                                )
                                + job.command
                );
            }
        }

        removeCompletedJobs();
    }

    private static void removeCompletedJobs() {
        Iterator<Job> iterator =
                JOBS.iterator();

        while (iterator.hasNext()) {
            Job job = iterator.next();

            if (!job.process.isAlive()) {
                try {
                    job.process.waitFor();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }

                iterator.remove();
            }
        }
    }

    private static String getMarker(
            Job job,
            List<Job> jobs
    ) {
        int highest = -1;
        int secondHighest = -1;

        for (Job candidate : jobs) {
            if (candidate.id > highest) {
                secondHighest = highest;
                highest = candidate.id;
            } else if (candidate.id > secondHighest) {
                secondHighest = candidate.id;
            }
        }

        if (job.id == highest) {
            return "+";
        }

        if (job.id == secondHighest) {
            return "-";
        }

        return " ";
    }

    private static String readInput()
            throws Exception {
        reapCompletedJobs();

        System.out.print("$ ");
        System.out.flush();

        StringBuilder input =
                new StringBuilder();

        boolean previousKeyWasTab = false;

        while (true) {
            int value = System.in.read();

            if (value == -1) {
                return null;
            }

            char ch = (char) value;

            if (ch == '\n' || ch == '\r') {
                System.out.println();
                return input.toString();
            }

            if (ch == '\t') {
                String currentInput =
                        input.toString();

                String commandName =
                        getCommandName(currentInput);

                if (currentInput.contains(" ")
                        && COMPLETIONS.containsKey(
                                commandName
                        )) {
                    String currentWord =
                            getCurrentWord(currentInput);

                    String previousWord =
                            getPreviousWord(currentInput);

                    List<String> matches =
                            runCompleter(
                                    COMPLETIONS.get(commandName),
                                    commandName,
                                    currentWord,
                                    previousWord,
                                    currentInput
                            );

                    matches =
                            new ArrayList<>(
                                    new TreeSet<>(matches)
                            );

                    if (matches.isEmpty()) {
                        System.out.print('\u0007');
                        previousKeyWasTab = false;
                    } else if (matches.size() == 1) {
                        replaceCurrentWord(
                                input,
                                currentWord,
                                matches.get(0) + " "
                        );

                        previousKeyWasTab = false;
                    } else {
                        String commonPrefix =
                                longestCommonPrefix(matches);

                        if (commonPrefix.length()
                                > currentWord.length()) {
                            String remaining =
                                    commonPrefix.substring(
                                            currentWord.length()
                                    );

                            input.append(remaining);
                            System.out.print(remaining);
                            previousKeyWasTab = false;
                        } else if (!previousKeyWasTab) {
                            System.out.print('\u0007');
                            previousKeyWasTab = true;
                        } else {
                            System.out.println();

                            System.out.println(
                                    String.join(
                                            "  ",
                                            matches
                                    )
                            );

                            System.out.print(
                                    "$ " + input
                            );

                            previousKeyWasTab = false;
                        }
                    }

                    System.out.flush();
                    continue;
                }

                int lastSpace =
                        currentInput.lastIndexOf(' ');

                boolean completingCommand =
                        lastSpace == -1;

                String prefix =
                        completingCommand
                                ? currentInput
                                : currentInput.substring(
                                        lastSpace + 1
                                );

                List<String> matches =
                        completingCommand
                                ? findCommandCompletions(prefix)
                                : findFilenameCompletions(prefix);

                if (matches.size() == 1) {
                    String completion =
                            matches.get(0);

                    String suffix =
                            completion.endsWith("/")
                                    ? ""
                                    : " ";

                    String remaining =
                            completion.substring(
                                    prefix.length()
                            ) + suffix;

                    input.append(remaining);
                    System.out.print(remaining);
                    previousKeyWasTab = false;
                } else if (matches.size() > 1) {
                    String commonPrefix =
                            longestCommonPrefix(matches);

                    if (commonPrefix.length()
                            > prefix.length()) {
                        String remaining =
                                commonPrefix.substring(
                                        prefix.length()
                                );

                        input.append(remaining);
                        System.out.print(remaining);
                        previousKeyWasTab = false;
                    } else if (!previousKeyWasTab) {
                        System.out.print('\u0007');
                        previousKeyWasTab = true;
                    } else {
                        System.out.println();

                        System.out.println(
                                String.join(
                                        "  ",
                                        matches
                                )
                        );

                        System.out.print(
                                "$ " + input
                        );

                        previousKeyWasTab = false;
                    }
                } else {
                    System.out.print('\u0007');
                    previousKeyWasTab = false;
                }

                System.out.flush();
                continue;
            }

            previousKeyWasTab = false;

            if (ch == 127 || ch == '\b') {
                if (input.length() > 0) {
                    input.deleteCharAt(
                            input.length() - 1
                    );

                    System.out.print("\b \b");
                    System.out.flush();
                }

                continue;
            }

            input.append(ch);
            System.out.print(ch);
            System.out.flush();
        }
    }

    private static void replaceCurrentWord(
            StringBuilder input,
            String currentWord,
            String replacement
    ) {
        for (int i = 0;
             i < currentWord.length();
             i++) {
            input.deleteCharAt(
                    input.length() - 1
            );

            System.out.print("\b \b");
        }

        input.append(replacement);
        System.out.print(replacement);
    }

    private static String getCommandName(
            String input
    ) {
        String trimmed =
                input.stripLeading();

        int firstSpace =
                trimmed.indexOf(' ');

        if (firstSpace == -1) {
            return trimmed;
        }

        return trimmed.substring(
                0,
                firstSpace
        );
    }

    private static String getCurrentWord(
            String input
    ) {
        if (input.endsWith(" ")) {
            return "";
        }

        int lastSpace =
                input.lastIndexOf(' ');

        if (lastSpace == -1) {
            return input;
        }

        return input.substring(
                lastSpace + 1
        );
    }

    private static String getPreviousWord(
            String input
    ) {
        String trimmedRight =
                input.stripTrailing();

        if (trimmedRight.isEmpty()) {
            return "";
        }

        String[] words =
                trimmedRight.split("\\s+");

        if (input.endsWith(" ")) {
            return words[words.length - 1];
        }

        if (words.length < 2) {
            return "";
        }

        return words[words.length - 2];
    }

    private static List<String> runCompleter(
            String scriptPath,
            String commandName,
            String currentWord,
            String previousWord,
            String commandLine
    ) throws Exception {
        List<String> matches =
                new ArrayList<>();

        ProcessBuilder processBuilder =
                new ProcessBuilder(
                        scriptPath,
                        commandName,
                        currentWord,
                        previousWord
                );

        Map<String, String> environment =
                processBuilder.environment();

        environment.put(
                "COMP_LINE",
                commandLine
        );

        environment.put(
                "COMP_POINT",
                String.valueOf(
                        commandLine.getBytes(
                                StandardCharsets.UTF_8
                        ).length
                )
        );

        Process process =
                processBuilder.start();

        try (
                BufferedReader reader =
                        new BufferedReader(
                                new InputStreamReader(
                                        process.getInputStream()
                                )
                        )
        ) {
            String line;

            while ((line = reader.readLine()) != null) {
                if (!line.isEmpty()) {
                    matches.add(line);
                }
            }
        }

        process.waitFor();

        return matches;
    }

    private static List<String> findCommandCompletions(
            String prefix
    ) {
        Set<String> matches =
                new TreeSet<>();

        for (String builtin : BUILTINS) {
            if (builtin.startsWith(prefix)) {
                matches.add(builtin);
            }
        }

        String pathValue =
                System.getenv("PATH");

        if (pathValue != null) {
            String[] directories =
                    pathValue.split(
                            File.pathSeparator
                    );

            for (String directory : directories) {
                File folder =
                        new File(directory);

                File[] files =
                        folder.listFiles();

                if (files == null) {
                    continue;
                }

                for (File file : files) {
                    String fileName =
                            file.getName();

                    if (file.isFile()
                            && file.canExecute()
                            && fileName.startsWith(prefix)) {
                        matches.add(fileName);
                    }
                }
            }
        }

        return new ArrayList<>(matches);
    }

    private static List<String> findFilenameCompletions(
            String prefix
    ) {
        Set<String> matches =
                new TreeSet<>();

        int lastSlash =
                prefix.lastIndexOf('/');

        String directoryPath;
        String filePrefix;
        String displayedPath;

        if (lastSlash >= 0) {
            directoryPath =
                    prefix.substring(
                            0,
                            lastSlash + 1
                    );

            filePrefix =
                    prefix.substring(
                            lastSlash + 1
                    );

            displayedPath =
                    directoryPath;
        } else {
            directoryPath = ".";
            filePrefix = prefix;
            displayedPath = "";
        }

        File directory =
                new File(directoryPath);

        File[] entries =
                directory.listFiles();

        if (entries == null) {
            return new ArrayList<>();
        }

        for (File entry : entries) {
            String name =
                    entry.getName();

            if (name.startsWith(filePrefix)) {
                String completion =
                        displayedPath + name;

                if (entry.isDirectory()) {
                    completion += "/";
                }

                matches.add(completion);
            }
        }

        return new ArrayList<>(matches);
    }

    private static String longestCommonPrefix(
            List<String> values
    ) {
        if (values.isEmpty()) {
            return "";
        }

        String prefix =
                values.get(0);

        for (int i = 1;
             i < values.size();
             i++) {
            String value =
                    values.get(i);

            while (!value.startsWith(prefix)) {
                prefix =
                        prefix.substring(
                                0,
                                prefix.length() - 1
                        );

                if (prefix.isEmpty()) {
                    return "";
                }
            }
        }

        return prefix;
    }

    private static void enableRawMode() {
        try {
            new ProcessBuilder(
                    "sh",
                    "-c",
                    "stty -icanon -echo min 1 time 0"
            ).inheritIO()
                    .start()
                    .waitFor();
        } catch (Exception ignored) {
        }
    }

    private static void disableRawMode() {
        try {
            new ProcessBuilder(
                    "sh",
                    "-c",
                    "stty sane"
            ).inheritIO()
                    .start()
                    .waitFor();
        } catch (Exception ignored) {
        }
    }

    private static List<String> parseInput(
            String input
    ) {
        List<String> parts =
                new ArrayList<>();

        StringBuilder current =
                new StringBuilder();

        boolean insideSingleQuotes = false;
        boolean insideDoubleQuotes = false;
        boolean argumentStarted = false;

        for (int i = 0;
             i < input.length();
             i++) {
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
                } else if (ch == '\\'
                        && i + 1 < input.length()) {
                    char next =
                            input.charAt(i + 1);

                    if (next == '"'
                            || next == '\\') {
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
                    current.append(
                            input.charAt(i + 1)
                    );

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
            } else if (ch == '|') {
                addCurrentPart(
                        parts,
                        current,
                        argumentStarted
                );

                parts.add("|");
                argumentStarted = false;
            } else if (ch == '&') {
                addCurrentPart(
                        parts,
                        current,
                        argumentStarted
                );

                parts.add("&");
                argumentStarted = false;
            } else if (ch == '2'
                    && i + 2 < input.length()
                    && input.charAt(i + 1) == '>'
                    && input.charAt(i + 2) == '>') {
                addCurrentPart(
                        parts,
                        current,
                        argumentStarted
                );

                parts.add("2>>");
                argumentStarted = false;
                i += 2;
            } else if (ch == '1'
                    && i + 2 < input.length()
                    && input.charAt(i + 1) == '>'
                    && input.charAt(i + 2) == '>') {
                addCurrentPart(
                        parts,
                        current,
                        argumentStarted
                );

                parts.add("1>>");
                argumentStarted = false;
                i += 2;
            } else if (ch == '2'
                    && i + 1 < input.length()
                    && input.charAt(i + 1) == '>') {
                addCurrentPart(
                        parts,
                        current,
                        argumentStarted
                );

                parts.add("2>");
                argumentStarted = false;
                i++;
            } else if (ch == '1'
                    && i + 1 < input.length()
                    && input.charAt(i + 1) == '>') {
                addCurrentPart(
                        parts,
                        current,
                        argumentStarted
                );

                parts.add("1>");
                argumentStarted = false;
                i++;
            } else if (ch == '>'
                    && i + 1 < input.length()
                    && input.charAt(i + 1) == '>') {
                addCurrentPart(
                        parts,
                        current,
                        argumentStarted
                );

                parts.add(">>");
                argumentStarted = false;
                i++;
            } else if (ch == '>') {
                addCurrentPart(
                        parts,
                        current,
                        argumentStarted
                );

                parts.add(">");
                argumentStarted = false;
            } else if (Character.isWhitespace(ch)) {
                if (argumentStarted) {
                    parts.add(
                            current.toString()
                    );

                    current.setLength(0);
                    argumentStarted = false;
                }
            } else {
                current.append(ch);
                argumentStarted = true;
            }
        }

        if (argumentStarted) {
            parts.add(
                    current.toString()
            );
        }

        return parts;
    }

    private static void addCurrentPart(
            List<String> parts,
            StringBuilder current,
            boolean argumentStarted
    ) {
        if (argumentStarted) {
            parts.add(
                    current.toString()
            );

            current.setLength(0);
        }
    }

    private static String findExecutable(
            String commandName
    ) {
        String pathVariable =
                System.getenv("PATH");

        if (pathVariable == null) {
            return null;
        }

        String[] directories =
                pathVariable.split(
                        File.pathSeparator
                );

        for (String directory : directories) {
            File file =
                    new File(
                            directory,
                            commandName
                    );

            if (file.isFile()
                    && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }
}