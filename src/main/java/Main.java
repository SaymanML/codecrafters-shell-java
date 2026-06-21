import java.io.*;
import java.util.*;
import java.nio.file.*;

public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        Set<String> builtins = new HashSet<>(Arrays.asList("echo", "exit", "type", "pwd"));

        while (true) {
            System.out.print("$ ");
            
            if (!sc.hasNextLine()) break;
            
            String input = sc.nextLine();
            if (input.trim().isEmpty()) continue;

            String[] rawCommands = input.split("\\|");
            
            if (rawCommands.length == 1) {
                List<String> cmdArgs = parseCommand(rawCommands[0].trim());
                if (cmdArgs.isEmpty()) continue;
                
                String command = cmdArgs.get(0);
                
                if (command.equals("exit")) {
                    int status = 0;
                    if (cmdArgs.size() > 1) {
                        try {
                            status = Integer.parseInt(cmdArgs.get(1));
                        } catch (NumberFormatException e) {
                        }
                    }
                    System.exit(status);
                } else if (command.equals("echo")) {
                    System.out.println(String.join(" ", cmdArgs.subList(1, cmdArgs.size())));
                    continue;
                } else if (command.equals("pwd")) {
                    System.out.println(Paths.get("").toAbsolutePath().normalize().toString());
                    continue;
                } else if (command.equals("type")) {
                    if (cmdArgs.size() > 1) {
                        String targetCmd = cmdArgs.get(1);
                        if (builtins.contains(targetCmd)) {
                            System.out.println(targetCmd + " is a shell builtin");
                        } else {
                            String path = getExecutablePath(targetCmd);
                            if (path != null) {
                                System.out.println(targetCmd + " is " + path);
                            } else {
                                System.out.println(targetCmd + ": not found");
                            }
                        }
                    }
                    continue;
                }
            }

            List<ProcessBuilder> builders = new ArrayList<>();

            for (String rawCmd : rawCommands) {
                List<String> tokens = parseCommand(rawCmd.trim());
                List<String> finalArgs = new ArrayList<>();
                String stdoutFile = null;
                boolean appendStdout = false;
                String stderrFile = null;
                boolean appendStderr = false;
                
                for (int i = 0; i < tokens.size(); i++) {
                    String token = tokens.get(i);
                    if (token.equals(">") || token.equals("1>")) {
                        if (i + 1 < tokens.size()) stdoutFile = tokens.get(++i);
                        appendStdout = false;
                    } else if (token.equals(">>") || token.equals("1>>")) {
                        if (i + 1 < tokens.size()) stdoutFile = tokens.get(++i);
                        appendStdout = true;
                    } else if (token.equals("2>")) {
                        if (i + 1 < tokens.size()) stderrFile = tokens.get(++i);
                        appendStderr = false;
                    } else if (token.equals("2>>")) {
                        if (i + 1 < tokens.size()) stderrFile = tokens.get(++i);
                        appendStderr = true;
                    } else {
                        finalArgs.add(token);
                    }
                }

                if (finalArgs.isEmpty()) continue;

                ProcessBuilder pb = new ProcessBuilder(finalArgs);
                
                if (stdoutFile != null) {
                    File file = new File(stdoutFile);
                    pb.redirectOutput(appendStdout ? ProcessBuilder.Redirect.appendTo(file) : ProcessBuilder.Redirect.to(file));
                }
                
                if (stderrFile != null) {
                    File file = new File(stderrFile);
                    pb.redirectError(appendStderr ? ProcessBuilder.Redirect.appendTo(file) : ProcessBuilder.Redirect.to(file));
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                }
                
                builders.add(pb);
            }

            if (builders.isEmpty()) continue;

            try {
                Process lastProcess;
                
                if (builders.size() == 1) {
                    lastProcess = builders.get(0).start();
                } else {
                    List<Process> processes = ProcessBuilder.startPipeline(builders);
                    lastProcess = processes.get(processes.size() - 1);
                }
                
                if (lastProcess.getInputStream() != null) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(lastProcess.getInputStream()));
                    String line;
                    while ((line = reader.readLine()) != null) {
                        System.out.println(line);
                    }
                }
                
                lastProcess.waitFor();
                
            } catch (Exception e) {
                List<String> errArgs = parseCommand(rawCommands[0].trim());
                if (!errArgs.isEmpty()) {
                    System.out.println(errArgs.get(0) + ": command not found");
                }
            }
        }
        
        sc.close();
    }

    private static List<String> parseCommand(String cmd) {
        List<String> tokens = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inSingle = false;
        boolean inDouble = false;
        boolean inToken = false;

        for (int i = 0; i < cmd.length(); i++) {
            char c = cmd.charAt(i);

            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                inToken = true;
            } else if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                inToken = true;
            } else if (c == ' ' && !inSingle && !inDouble) {
                if (inToken) {
                    tokens.add(sb.toString());
                    sb.setLength(0);
                    inToken = false;
                }
            } else {
                sb.append(c);
                inToken = true;
            }
        }
        
        if (inToken) {
            tokens.add(sb.toString());
        }
        
        return tokens;
    }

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