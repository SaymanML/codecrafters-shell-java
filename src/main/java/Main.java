import java.io.*;
import java.util.*;
import java.nio.file.*;

public class Main {
    
    static class Job {
        int id;
        int pid;
        Process process;
        String command;
        String status;

        public Job(int id, int pid, Process process, String command, String status) {
            this.id = id;
            this.pid = pid;
            this.process = process;
            this.command = command;
            this.status = status;
        }
    }

    static List<Job> backgroundJobs = new ArrayList<>();
    static Path currentDir = Paths.get("").toAbsolutePath();

    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        Set<String> builtins = new HashSet<>(Arrays.asList("echo", "exit", "type", "pwd", "cd", "jobs"));

        while (true) {
            // Automatic reaping before each prompt
            Iterator<Job> autoIt = backgroundJobs.iterator();
            int currentNumJobs = backgroundJobs.size();
            int index = 0;
            
            while (autoIt.hasNext()) {
                Job job = autoIt.next();
                String marker = (index == currentNumJobs - 1) ? "+" : (index == currentNumJobs - 2) ? "-" : " ";
                
                if (job.process != null && !job.process.isAlive()) {
                    job.status = "Done";
                    String cmdStr = job.command;
                    int lastAmp = cmdStr.lastIndexOf('&');
                    if (lastAmp != -1) {
                        cmdStr = cmdStr.substring(0, lastAmp).trim();
                    }
                    System.out.println(String.format("[%d]%s  %-24s%s", job.id, marker, job.status, cmdStr));
                    autoIt.remove(); 
                }
                index++;
            }

            System.out.print("$ ");
            
            if (!sc.hasNextLine()) break;
            
            String input = sc.nextLine();
            if (input.trim().isEmpty()) continue;

            // Quote-aware splitting for pipes
            List<String> rawCommandsList = new ArrayList<>();
            StringBuilder currentCmd = new StringBuilder();
            boolean inSingle = false;
            boolean inDouble = false;
            
            for (int i = 0; i < input.length(); i++) {
                char c = input.charAt(i);
                if (c == '\\' && !inSingle) {
                    currentCmd.append(c);
                    if (i + 1 < input.length()) {
                        currentCmd.append(input.charAt(++i));
                    }
                } else if (c == '\'' && !inDouble) {
                    inSingle = !inSingle;
                    currentCmd.append(c);
                } else if (c == '"' && !inSingle) {
                    inDouble = !inDouble;
                    currentCmd.append(c);
                } else if (c == '|' && !inSingle && !inDouble) {
                    rawCommandsList.add(currentCmd.toString());
                    currentCmd.setLength(0);
                } else {
                    currentCmd.append(c);
                }
            }
            rawCommandsList.add(currentCmd.toString());
            String[] rawCommands = rawCommandsList.toArray(new String[0]);
            
            boolean runInBackground = false;
            
            // New Concurrent Pipeline Management Variables
            Object prevOutput = null; // Carries either byte[] (from builtins) or Process (from external commands)
            List<Process> activeProcesses = new ArrayList<>();
            List<Thread> activePumpers = new ArrayList<>();
            Process lastProcess = null;

            for (int j = 0; j < rawCommands.length; j++) {
                String rawCmd = rawCommands[j];
                List<String> tokens = parseCommand(rawCmd.trim());
                
                if (j == rawCommands.length - 1 && !tokens.isEmpty() && tokens.get(tokens.size() - 1).equals("&")) {
                    runInBackground = true;
                    tokens.remove(tokens.size() - 1);
                }
                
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
                
                String command = finalArgs.get(0);
                boolean isLast = (j == rawCommands.length - 1);
                
                if (builtins.contains(command)) {
                    // Built-ins Evaluation
                    
                    // If the previous command was external, we aren't reading it (built-ins ignore stdin).
                    // Close its stdout stream safely so we don't leave hanging pipes.
                    if (prevOutput instanceof Process) {
                        try { ((Process) prevOutput).getInputStream().close(); } catch (Exception e) {}
                    }

                    if (stdoutFile != null) ensureFile(stdoutFile, appendStdout);
                    if (stderrFile != null) ensureFile(stderrFile, appendStderr);

                    String outStr = null;

                    if (command.equals("exit")) {
                        int status = 0;
                        if (finalArgs.size() > 1) {
                            try { status = Integer.parseInt(finalArgs.get(1)); } 
                            catch (NumberFormatException e) {}
                        }
                        System.exit(status);
                    } else if (command.equals("echo")) {
                        outStr = String.join(" ", finalArgs.subList(1, finalArgs.size()));
                    } else if (command.equals("pwd")) {
                        outStr = currentDir.toString();
                    } else if (command.equals("cd")) {
                        if (finalArgs.size() > 1) {
                            String dirArg = finalArgs.get(1);
                            if (dirArg.startsWith("~")) {
                                String home = System.getenv("HOME");
                                if (home != null) dirArg = home + dirArg.substring(1);
                            }
                            Path newDir = currentDir.resolve(dirArg).normalize();
                            
                            if (Files.isDirectory(newDir)) {
                                currentDir = newDir;
                            } else {
                                String errorMsg = "cd: " + finalArgs.get(1) + ": No such file or directory";
                                if (stderrFile != null) writeOutput(errorMsg, stderrFile, appendStderr);
                                else System.out.println(errorMsg);
                            }
                        }
                    } else if (command.equals("type")) {
                        if (finalArgs.size() > 1) {
                            String targetCmd = finalArgs.get(1);
                            if (builtins.contains(targetCmd)) {
                                outStr = targetCmd + " is a shell builtin";
                            } else {
                                String path = getExecutablePath(targetCmd);
                                if (path != null) {
                                    outStr = targetCmd + " is " + path;
                                } else {
                                    outStr = targetCmd + ": not found";
                                }
                            }
                        }
                    } else if (command.equals("jobs")) {
                        List<String> jobLines = new ArrayList<>();
                        Iterator<Job> iterator = backgroundJobs.iterator();
                        int numJobs = backgroundJobs.size();
                        int k = 0;
                        
                        while (iterator.hasNext()) {
                            Job job = iterator.next();
                            String marker = (k == numJobs - 1) ? "+" : (k == numJobs - 2) ? "-" : " ";
                            
                            if (job.process != null && !job.process.isAlive()) {
                                job.status = "Done";
                                String cmdStr = job.command;
                                int lastAmp = cmdStr.lastIndexOf('&');
                                if (lastAmp != -1) cmdStr = cmdStr.substring(0, lastAmp).trim();
                                jobLines.add(String.format("[%d]%s  %-24s%s", job.id, marker, job.status, cmdStr));
                                iterator.remove(); 
                            } else {
                                jobLines.add(String.format("[%d]%s  %-24s%s", job.id, marker, job.status, job.command));
                            }
                            k++;
                        }
                        if (!jobLines.isEmpty()) {
                            outStr = String.join("\n", jobLines);
                        }
                    }
                    
                    // Routing logic: evaluate and dump the resulting byte buffer
                    if (outStr != null) {
                        if (stdoutFile != null) {
                            writeOutput(outStr, stdoutFile, appendStdout);
                            prevOutput = new byte[0];
                        } else if (isLast) {
                            System.out.println(outStr);
                            prevOutput = new byte[0];
                        } else {
                            prevOutput = (outStr + "\n").getBytes();
                        }
                    } else {
                        prevOutput = new byte[0];
                    }
                    
                    lastProcess = null;

                } else {
                    // External Command Execution
                    ProcessBuilder pb = new ProcessBuilder(finalArgs);
                    pb.directory(currentDir.toFile());
                    
                    if (stderrFile != null) {
                        pb.redirectError(appendStderr ? ProcessBuilder.Redirect.appendTo(new File(stderrFile)) : ProcessBuilder.Redirect.to(new File(stderrFile)));
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }

                    if (stdoutFile != null) {
                        pb.redirectOutput(appendStdout ? ProcessBuilder.Redirect.appendTo(new File(stdoutFile)) : ProcessBuilder.Redirect.to(new File(stdoutFile)));
                    } else if (isLast) {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.PIPE);
                    }
                    
                    if (j == 0) {
                        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                    } else {
                        pb.redirectInput(ProcessBuilder.Redirect.PIPE);
                    }
                    
                    try {
                        Process p = pb.start();
                        activeProcesses.add(p);
                        lastProcess = p;
                        
                        // Set up streams safely connecting output from previous to the current
                        if (j > 0) {
                            if (prevOutput instanceof byte[]) {
                                byte[] data = (byte[]) prevOutput;
                                OutputStream pos = p.getOutputStream();
                                if (data != null && data.length > 0) {
                                    pos.write(data);
                                }
                                pos.flush();
                                pos.close(); 
                            } else if (prevOutput instanceof Process) {
                                Process prevP = (Process) prevOutput;
                                InputStream pis = prevP.getInputStream();
                                OutputStream pos = p.getOutputStream();
                                
                                // Create concurrent pumping threads
                                Thread pumper = new Thread(() -> {
                                    try {
                                        byte[] buffer = new byte[8192];
                                        int read;
                                        while ((read = pis.read(buffer)) != -1) {
                                            pos.write(buffer, 0, read);
                                            pos.flush(); // Crucial to prevent blocking
                                        }
                                    } catch (IOException e) {
                                        // End pipe broke (e.g. `head` exited). 
                                        // This destroys the source process, correctly simulating SIGPIPE!
                                        prevP.destroy();
                                    } finally {
                                        try { pos.close(); } catch (Exception e) {}
                                        try { pis.close(); } catch (Exception e) {}
                                    }
                                });
                                pumper.start();
                                activePumpers.add(pumper);
                            } else {
                                p.getOutputStream().close();
                            }
                        }
                        
                        prevOutput = p; // Register the active process to hand to the next loop iteration

                    } catch (IOException e) {
                        System.out.println(command + ": command not found");
                        break; 
                    }
                }
            }

            if (runInBackground && lastProcess != null) {
                int maxId = 0;
                for (Job jb : backgroundJobs) {
                    if (jb.id > maxId) maxId = jb.id;
                }
                int jobId = maxId + 1;
                
                backgroundJobs.add(new Job(jobId, (int)lastProcess.pid(), lastProcess, input.trim(), "Running"));
                System.out.println("[" + jobId + "] " + lastProcess.pid());
            } else {
                // Foreground jobs: block main thread until streams are fully exhausted and tasks complete
                for (Thread t : activePumpers) {
                    try { t.join(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                }
                for (Process p : activeProcesses) {
                    try { p.waitFor(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                }
            }
        }
        
        sc.close();
    }

    private static void ensureFile(String path, boolean append) {
        try {
            File f = new File(path);
            if (f.getParentFile() != null) {
                f.getParentFile().mkdirs();
            }
            new FileOutputStream(f, append).close();
        } catch (Exception e) {}
    }

    private static void writeOutput(String out, String file, boolean append) {
        if (file != null) {
            try {
                Files.write(Paths.get(file), (out + "\n").getBytes(), 
                    StandardOpenOption.CREATE, 
                    append ? StandardOpenOption.APPEND : StandardOpenOption.TRUNCATE_EXISTING);
            } catch (Exception e) {}
        } else {
            System.out.println(out);
        }
    }

    private static List<String> parseCommand(String cmd) {
        List<String> tokens = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean inSingle = false;
        boolean inDouble = false;
        boolean inToken = false;

        for (int i = 0; i < cmd.length(); i++) {
            char c = cmd.charAt(i);

            if (c == '\\') {
                if (inSingle) {
                    sb.append(c);
                    inToken = true;
                } else if (inDouble) {
                    if (i + 1 < cmd.length()) {
                        char next = cmd.charAt(i + 1);
                        if (next == '\\' || next == '"' || next == '$' || next == '`' || next == '\n') {
                            sb.append(next);
                            i++; 
                        } else {
                            sb.append(c); 
                        }
                    } else {
                        sb.append(c);
                    }
                    inToken = true;
                } else {
                    if (i + 1 < cmd.length()) {
                        sb.append(cmd.charAt(i + 1));
                        i++; 
                        inToken = true;
                    }
                }
            } else if (c == '\'' && !inDouble) {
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