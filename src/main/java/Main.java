import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        
        1. Code Without Comments
Java
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        
        while (true) {
            System.out.print("$ ");
            System.out.flush();
            
            if (!scanner.hasNextLine()) {
                break;
            }
            
            String input = scanner.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }
            
            String command = input.split(" ")[0];
            if (command.equals("exit")) {
                System.exit(0);

            } else if (command.equals("echo")) {
                if (input.length() > 5) {
                    System.out.println(input.substring(5));
                } else {
                    System.out.println();
                }
                continue;

            } else if (command.equals("type")) {
                if (input.length() > 5) {
                    String target = input.substring(5).trim();
                    if (target.equals("exit") || target.equals("echo") || target.equals("type")) {
                        System.out.println(target + " is a shell builtin");
                    } else {
                        System.out.println(target + ": not found");
                    }
                } else {
                    System.out.println("type: missing operand");
                }
                continue;
            }
            
            System.out.println(command + ": command not found");
        }
    }
}
