import java.io.*;
import java.util.*;

public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        
        while (true) {
            System.out.print("$ ");
            System.out.flush();
            
            if (!sc.hasNextLine()) {
                break;
            }
            
            String rawIn = sc.nextLine().trim();
            if (rawIn.isEmpty()) {
                continue;
            }
            
            String[] tokens = rawIn.split("\\s+");
            String cmd = tokens[0];
            
            if (cmd.equals("exit")) {
                System.exit(0);
            } else if (cmd.equals("echo")) {
                if (rawIn.length() > 5) {
                    System.out.println(rawIn.substring(5));
                } else {
                    System.out.println();
                }
                continue;
            } else if (cmd.equals("type")) {
                if (rawIn.length() > 5) {
                    String target = rawIn.substring(5).trim();
                    
                    if (target.equals("exit") || target.equals("echo") || target.equals("type")) {
                        System.out.println(target + " is a shell builtin");
                    } else {
                        String envPath = System.getenv("PATH");
                        boolean found = false;
                        
                        if (envPath != null) {
                            String[] dirs = envPath.split(File.pathSeparator);
                            for (String dir : dirs) {
                                File f = new File(dir, target);
                                if (f.exists() && f.canExecute()) {
                                    System.out.println(target + " is " + f.getAbsolutePath());
                                    found = true;
                                    break;
                                }
                            }
                        }
                        
                        if (!found) {
                            System.out.println(target + ": not found");
                        }
                    }
                } else {
                    System.out.println("type: missing operand");
                }
                continue;
            } else {
                String envPath = System.getenv("PATH");
                File exeFile = null;
                
                if (envPath != null) {
                    String[] dirs = envPath.split(File.pathSeparator);
                    for (String dir : dirs) {
                        File f = new File(dir, cmd);
                        if (f.exists() && f.canExecute()) {
                            exeFile = f;
                            break;
                        }
                    }
                }
                
                if (exeFile != null) {
                    try {
                        ProcessBuilder pb = new ProcessBuilder(tokens);
                        pb.inheritIO();
                        Process p = pb.start();
                        p.waitFor();
                        continue;
                    } catch (Exception e) {
                        System.out.println(cmd + ": command not found");
                        continue;
                    }
                }
            }
            
            System.out.println(cmd + ": command not found");
        }
    }
}