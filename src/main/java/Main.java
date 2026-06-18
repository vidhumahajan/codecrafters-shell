import java.util.Scanner;
import java.io.File;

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
                if (parts.length > 1 && parts[1].equals("0")) {
                    System.exit(0);
                } else {
                    System.exit(0);
                }
            } else if (command.equals("pwd")) {
                String currentDirectory = System.getProperty("user.dir");
                System.out.println(currentDirectory);
            } else {
                System.out.println(command + ": command not found");
            }
        }
        
        scanner.close();
    }
}