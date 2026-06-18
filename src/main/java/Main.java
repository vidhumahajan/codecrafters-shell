import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            String[] parts = input.split("\\s+");
            String command = parts[0];

            if (command.equals("exit")) {
                System.exit(0);
            } else if (command.equals("pwd")) {
                String currentDirectory = System.getProperty("user.dir");
                System.out.println(currentDirectory);
            } else if (command.equals("type")) {
                if (parts.length > 1) {
                    String targetCmd = parts[1];
                    if (targetCmd.equals("exit") || targetCmd.equals("pwd") || targetCmd.equals("type")) {
                        System.out.println(targetCmd + " is a shell builtin");
                    } else {
                        System.out.println(targetCmd + ": not found");
                    }
                }
            } else {
                System.out.println(command + ": command not found");
            }
        }
        
        scanner.close();
    }