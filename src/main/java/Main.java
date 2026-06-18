import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
 
public class Main {
 
    private static final Set<String> BUILTINS = new HashSet<>(
        Arrays.asList("echo", "exit", "type", "pwd", "cd")
    );
 
    public static void main(String[] args) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        File currentDirectory = new File(System.getProperty("user.dir"));
 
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
 
            String[] parts = input.split("\\s+");
            String command = parts[0];
 
            switch (command) {
                case "pwd":
                    System.out.println(currentDirectory.getAbsolutePath());
                    break;
 
                case "type":
                    if (parts.length < 2) {
                        System.out.println("type: missing argument");
                    } else {
                        String target = parts[1];
                        if (BUILTINS.contains(target)) {
                            System.out.println(target + " is a shell builtin");
                        } else {
                            String path = findInPath(target);
                            if (path != null) {
                                System.out.println(target + " is " + path);
                            } else {
                                System.out.println(target + ": not found");
                            }
                        }
                    }
                    break;
 
                case "echo":
                    System.out.println(input.substring(5).trim());
                    break;
 
                case "cd":
                    if (parts.length < 2 || parts[1].equals("~")) {
                        currentDirectory = new File(System.getProperty("user.home"));
                    } else {
                        File newDir = new File(parts[1]);
                        if (!newDir.isAbsolute()) {
                            newDir = new File(currentDirectory, parts[1]);
                        }
                        newDir = newDir.getCanonicalFile();
                        if (newDir.exists() && newDir.isDirectory()) {
                            currentDirectory = newDir;
                        } else {
                            System.out.println("cd: " + parts[1] + ": No such file or directory");
                        }
                    }
                    break;
 
                case "exit":
                    int exitCode = 0;
                    if (parts.length > 1) {
                        try {
                            exitCode = Integer.parseInt(parts[1]);
                        } catch (NumberFormatException e) {
                            // default to 0
                        }
                    }
                    System.exit(exitCode);
                    break;
 
                default:
                    runExternalCommand(parts, currentDirectory);
                    break;
            }
        }
    }
 
    private static String findInPath(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;
        for (String dir : pathEnv.split(":")) {
            File f = new File(dir, command);
            if (f.exists() && f.canExecute()) {
                return f.getAbsolutePath();
            }
        }
        return null;
    }
 
    private static void runExternalCommand(String[] parts, File workingDir) {
        try {
            List<String> commandList = new ArrayList<>();
            for (String part : parts) {
                commandList.add(part);
            }
 
            ProcessBuilder pb = new ProcessBuilder(commandList);
            pb.directory(workingDir);
            pb.inheritIO();
 
            Process process = pb.start();
            process.waitFor();
 
        } catch (IOException e) {
            System.out.println(parts[0] + ": command not found");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
 