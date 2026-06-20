import java.io.*;
import java.util.*;

public class ShellPipeline {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);

        System.out.print("$ ");
        if (!sc.hasNextLine()) {
            sc.close();
            return;
        }
        
        String input = sc.nextLine();
        String[] rawCommands = input.split("\\|");
        List<ProcessBuilder> builders = new ArrayList<>();

        for (String rawCmd : rawCommands) {
            String[] cmdArgs = rawCmd.trim().split("\\s+");
            ProcessBuilder pb = new ProcessBuilder(cmdArgs);
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            builders.add(pb);
        }

        try {
            List<Process> processes = ProcessBuilder.startPipeline(builders);
            Process lastProcess = processes.get(processes.size() - 1);
            
            BufferedReader reader = new BufferedReader(new InputStreamReader(lastProcess.getInputStream()));
            String line;
            while ((line = reader.readLine()) != null) {
                System.out.println(line);
            }
            
            lastProcess.waitFor();
            
        } catch (Exception e) {
            System.err.println("Pipeline execution failed: " + e.getMessage());
        } finally {
            sc.close();
        }
    }
}