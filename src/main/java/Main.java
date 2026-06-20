import java.io.*;
import java.util.*;

public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        
        // Define the builtins our shell currently supports
        Set<String> builtins = new HashSet<>(Arrays.asList("echo", "exit", "type", "pwd"));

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
            
            // --- BUILTIN CHECK ---
            if (rawCommands.length == 1) {
                String[] cmdArgs = rawCommands[0].trim().split("\\s+");
                String command = cmdArgs[0];
                
                // Handle 'pwd' builtin
                if (command.equals("pwd")) {
                    System.out.println(System.getProperty("user.dir"));
                    continue;
                } 
                // Handle 'type' builtin
                else if (command.equals("type")) {
                    if (cmdArgs.length > 1) {
                        String targetCmd = cmdArgs[1];
                        
                        // Check if the target is a known builtin
                        if (builtins.contains(targetCmd)) {
                            System.out.println(targetCmd + " is a shell builtin");
                        } else {
                            // If not a builtin, check if it exists in the system PATH
                            String path = getExecutablePath(targetCmd);
                            if (path != null) {
                                System.out.println(targetCmd + " is " + path);
                            } else {
                                System.out.println(targetCmd + ": not found");
                            }
                        }
                    }
                    continue; // Skip external execution since 'type' is handled
                }
            }

            // --- EXTERNAL COMMAND / PIPELINE EXECUTION ---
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
                // Ignore the error output for invalid commands to match standard shell behavior closely
                System.out.println(rawCommands[0].trim().split("\\s+")[0] + ": command not found");
            }
        }
        
        sc.close();
    }

    /**
     * Helper method to find the absolute path of a command in the system PATH.
     */
    private static String getExecutablePath(String cmd) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            String[] paths = pathEnv.split(File.pathSeparator);
            for (String path : paths) {
                File file = new File(path, cmd);
                if (file.exists() && file.canExecute()) {
                    return file.getAbsolutePath();
                }
            }
        }
        return null;
    }
}