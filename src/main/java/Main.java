import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        
        Scanner sc = new Scanner(System.in);
        
        while (true) {
            System.out.print("$ ");
            System.out.flush();
            
            if (!sc.hasNextLine()) {
                break;
            }
            
            String input = sc.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }
            
            String command = input.split(" ")[0];
            
            if (command.equals("exit")) {
                String[] argsList = input.split(" ");
                if (argsList.length > 1 && argsList[1].equals("0")) {
                    System.exit(0);
                } else {
                    System.exit(0);
                }
            }
            

            System.out.println(command + ": command not found");
        }
    }
}
