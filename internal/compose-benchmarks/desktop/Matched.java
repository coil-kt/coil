package bench;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;

/** One JVM per release. Exactly one process at a time is allowed to advance its scene. */
public class Matched {
    public static void main(String[] args) throws Exception {
        var clock = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!clock.isCurrentThreadCpuTimeSupported() || !clock.isThreadAllocatedMemorySupported())
            throw new AssertionError("Thread accounting unavailable");
        clock.setThreadCpuTimeEnabled(true);
        clock.setThreadAllocatedMemoryEnabled(true);
        var in = new BufferedReader(new InputStreamReader(System.in));
        Workload trial = null;
        System.out.println("OK ready");
        while (true) {
            String msg = in.readLine();
            if (msg == null || msg.equals("exit")) break;
            if (msg.startsWith("open ")) {
                trial = new Workload(msg.substring(5));
                System.out.println("OK open");
            } else if (msg.equals("close")) {
                trial.close();
                trial = null;
                System.out.println("OK close");
            } else if (msg.equals("go")) {
                trial.reset();
                long bytes = clock.getCurrentThreadAllocatedBytes();
                long cpu = clock.getCurrentThreadCpuTime();
                long time = System.nanoTime();
                long value = trial.cycle();
                long elapsed = System.nanoTime() - time;
                long busy = clock.getCurrentThreadCpuTime() - cpu;
                long allocated = clock.getCurrentThreadAllocatedBytes() - bytes;
                trial.verify();
                System.out.println("NS " + java.util.Arrays.toString(trial.getNanos()));
                System.out.println("OK " + elapsed + " " + busy + " " + allocated + " " + value);
            } else throw new AssertionError(msg);
        }
        System.exit(0);
    }
}
