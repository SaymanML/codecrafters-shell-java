import java.io.*;
import java.util.*;

public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            
            if (!sc.hasNextLine()) {
                break;
            }
            
            String input = sc.nextLine();
            
            if (input.trim().isEmpty()) {
                continue;
            }

            String[] rawCommands = input.split("\\|");
            
            if (rawCommands.length == 1) {
                String[] cmdArgs = rawCommands[0].trim().split("\\s+");
                if (cmdArgs[0].equals("pwd")) {
                    System.out.println(System.getProperty("user.dir"));
                    continue;
                }
            }

            List<ProcessBuilder> builders = new ArrayList<>();

            for (String rawCmd : rawCommands) {
                String[] cmdArgs = rawCmd.trim().split("\\s+");
                ProcessBuilder pb = new ProcessBuilder(cmdArgs);
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                builders.add(pb);
            }

            try {
                Process lastProcess;
                
                if (builders.size() == 1) {
                    lastProcess = builders.get(0).start();
                } else {
                    List<Process> processes = ProcessBuilder.startPipeline(builders);
                    lastProcess = processes.get(processes.size() - 1);
                }
                
                BufferedReader reader = new BufferedReader(new InputStreamReader(lastProcess.getInputStream()));
                String line;
                while ((line = reader.readLine()) != null) {
                    System.out.println(line);
                }
                
                lastProcess.waitFor();
                
            } catch (Exception e) {
                System.err.println("Execution failed: " + e.getMessage());
            }
        }
        
        sc.close();
    }
}