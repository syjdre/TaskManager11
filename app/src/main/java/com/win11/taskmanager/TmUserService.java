package com.win11.taskmanager;

import android.content.Context;
import android.os.RemoteException;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

public class TmUserService extends ITmUserService.Stub {

    public TmUserService() {
    }

    public TmUserService(Context context) {
    }

    @Override
    public void destroy() {
        System.exit(0);
    }

    @Override
    public void exit() {
        destroy();
    }

    @Override
    public String getInfo() {
        String selinux = readFirstLine("/proc/self/attr/current");
        return "uid=" + android.os.Process.myUid() + ";pid=" + android.os.Process.myPid() + ";selinux=" + (selinux != null ? selinux : "");
    }

    @Override
    public String forceStop(String pkg) throws RemoteException {
        if (pkg == null || !pkg.matches("[a-zA-Z0-9_.]+")) {
            return "ERR:invalid package name";
        }
        String res = runCmd(new String[]{"am", "force-stop", pkg}, 15000);
        if (res != null && res.startsWith("OK:")) {
            return res;
        }
        String res2 = runCmd(new String[]{"am", "kill", pkg}, 12000);
        if (res2 != null && res2.startsWith("OK:")) {
            return res2;
        }
        return res != null ? res : "ERR:unknown error";
    }

    @Override
    public String getProcessesRss() throws RemoteException {
        StringBuilder sb = new StringBuilder();
        try {
            File proc = new File("/proc");
            File[] entries = proc.listFiles();
            if (entries != null) {
                for (File entry : entries) {
                    String pidName = entry.getName();
                    if (pidName.isEmpty()) continue;
                    boolean isNum = true;
                    for (int i = 0; i < pidName.length(); i++) {
                        if (!Character.isDigit(pidName.charAt(i))) { isNum = false; break; }
                    }
                    if (!isNum) continue;

                    String name = readProcessName(entry);
                    if (name == null || !name.contains(".") || name.startsWith("/")) continue;
                    long rssKb = readProcessRssKb(entry);
                    if (rssKb <= 0) continue;
                    sb.append(rssKb).append('|').append(name).append('\n');
                }
            }
        } catch (Throwable ignored) {}

        if (sb.length() < 20) {
            String out = runCmd(new String[]{"ps", "-A", "-o", "RSS,ARGS"}, 10000);
            if (out != null && out.startsWith("OK:")) {
                sb.setLength(0);
                String[] lines = out.substring(3).split("\n");
                for (String line : lines) {
                    String t = line.trim();
                    if (t.isEmpty()) continue;
                    String[] parts = t.split("\\s+");
                    if (parts.length < 2) continue;
                    try {
                        long kb = Long.parseLong(parts[0]);
                        String name = parts[1];
                        if (kb > 0 && name.contains(".") && !name.startsWith("/")) {
                            sb.append(kb).append('|').append(name).append('\n');
                        }
                    } catch (Exception ignored) {}
                }
            }
        }
        return sb.toString();
    }

    private static String readProcessName(File procDir) {
        String cmdline = readFirstLineRaw(new File(procDir, "cmdline"));
        if (cmdline != null && !cmdline.trim().isEmpty()) {
            String s = cmdline.replace('\u0000', ' ').trim();
            int sp = s.indexOf(' ');
            if (sp > 0) s = s.substring(0, sp);
            int colon = s.indexOf(':');
            if (colon > 0) s = s.substring(0, colon);
            return s;
        }
        String comm = readFirstLine(new File(procDir, "comm").getPath());
        if (comm != null) {
            comm = comm.trim();
            int colon = comm.indexOf(':');
            if (colon > 0) comm = comm.substring(0, colon);
            return comm;
        }
        return null;
    }

    private static long readProcessRssKb(File procDir) {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader(new File(procDir, "status")));
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("VmRSS:")) {
                    String[] parts = line.substring(6).trim().split("\\s+");
                    return Long.parseLong(parts[0]);
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (br != null) try { br.close(); } catch (Exception ignored) {}
        }
        return 0;
    }

    private static String readFirstLine(String path) {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader(path));
            return br.readLine();
        } catch (Exception e) {
            return null;
        } finally {
            if (br != null) try { br.close(); } catch (Exception ignored) {}
        }
    }

    private static String readFirstLineRaw(File file) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(file);
            byte[] buf = new byte[256];
            int n = in.read(buf);
            if (n <= 0) return null;
            return new String(buf, 0, n, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        } finally {
            if (in != null) try { in.close(); } catch (Exception ignored) {}
        }
    }

    private static String runCmd(String[] cmd, long timeoutMs) {
        Process p = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.redirectErrorStream(true);
            p = pb.start();
            BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                out.append(line).append('\n');
            }
            br.close();
            boolean finished = p.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!finished) {
                p.destroy();
                return "ERR:timeout";
            }
            int code = p.exitValue();
            String body = out.toString().trim();
            if (code == 0) return "OK:" + body;
            return "ERR:" + code + ":" + body;
        } catch (Exception e) {
            return "ERR:" + e.getMessage();
        } finally {
            if (p != null) p.destroy();
        }
    }
}
