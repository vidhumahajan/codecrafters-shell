import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    private static final List<String> history = new ArrayList<>();

    public static void main(String[] args) throws IOException {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            if (!scanner.hasNextLine()) {
                break;
            }
            String line = scanner.nextLine();

            if (line.trim().isEmpty()) {
                continue;
            }

            history.add(line);
            handleCommand(line);
        }
    }

    private static void handleCommand(String line) throws IOException {
        List<String> tokens = tokenize(line);
        if (tokens.isEmpty()) {
            return;
        }

        String command = tokens.get(0);

        switch (command) {
            case "exit":
                System.exit(0);
                return;
            case "echo":
                handleEcho(tokens);
                return;
            case "pwd":
                System.out.println(System.getProperty("user.dir"));
                return;
            case "cd":
                handleCd(tokens);
                return;
            case "history":
                handleHistory(tokens);
                return;
            default:
                runExternalCommand(tokens, command);
        }
    }

    private static void handleEcho(List<String> tokens) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < tokens.size(); i++) {
            if (i > 1) {
                sb.append(" ");
            }
            sb.append(tokens.get(i));
        }
        System.out.println(sb.toString());
    }

    private static void handleCd(List<String> tokens) {
        if (tokens.size() < 2) {
            return;
        }
        String path = tokens.get(1);
        if (path.equals("~")) {
            path = System.getenv("HOME");
        }
        java.io.File dir = new java.io.File(path);
        if (!dir.isAbsolute()) {
            dir = new java.io.File(System.getProperty("user.dir"), path);
        }
        try {
            dir = dir.getCanonicalFile();
        } catch (IOException e) {
            System.out.println("cd: " + path + ": No such file or directory");
            return;
        }
        if (dir.exists() && dir.isDirectory()) {
            System.setProperty("user.dir", dir.getAbsolutePath());
        } else {
            System.out.println("cd: " + path + ": No such file or directory");
        }
    }

    private static void handleHistory(List<String> tokens) {
        int start = 0;
        int total = history.size();

        if (tokens.size() > 1) {
            try {
                int n = Integer.parseInt(tokens.get(1));
                start = Math.max(0, total - n);
            } catch (NumberFormatException e) {
                start = 0;
            }
        }

        for (int i = start; i < total; i++) {
            System.out.printf("%5d  %s%n", i + 1, history.get(i));
        }
    }

    private static void runExternalCommand(List<String> tokens, String command) throws IOException {
        String pathEnv = System.getenv("PATH");
        boolean found = false;

        if (pathEnv != null) {
            for (String dirPath : pathEnv.split(":")) {
                java.io.File file = new java.io.File(dirPath, command);
                if (file.isFile() && file.canExecute()) {
                    found = true;
                    break;
                }
            }
        }

        if (!found) {
            System.out.println(command + ": command not found");
            return;
        }

        ProcessBuilder pb = new ProcessBuilder(tokens);
        pb.directory(new java.io.File(System.getProperty("user.dir")));
        pb.inheritIO();
        Process process = pb.start();
        try {
            process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static List<String> tokenize(String line) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);

            if (inSingleQuotes) {
                if (c == '\'') {
                    inSingleQuotes = false;
                } else {
                    current.append(c);
                }
            } else if (inDoubleQuotes) {
                if (c == '"') {
                    inDoubleQuotes = false;
                } else if (c == '\\' && i + 1 < line.length() &&
                        (line.charAt(i + 1) == '"' || line.charAt(i + 1) == '\\' || line.charAt(i + 1) == '$')) {
                    current.append(line.charAt(i + 1));
                    i++;
                } else {
                    current.append(c);
                }
            } else {
                if (c == '\'') {
                    inSingleQuotes = true;
                } else if (c == '"') {
                    inDoubleQuotes = true;
                } else if (c == '\\' && i + 1 < line.length()) {
                    current.append(line.charAt(i + 1));
                    i++;
                } else if (Character.isWhitespace(c)) {
                    if (current.length() > 0) {
                        tokens.add(current.toString());
                        current.setLength(0);
                    }
                } else {
                    current.append(c);
                }
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens;
    }
}