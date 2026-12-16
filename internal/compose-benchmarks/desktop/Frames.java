package bench;
import org.openjdk.jmh.annotations.*;
import java.util.concurrent.TimeUnit;

@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class Frames {
    @Param({"grid"}) public String scenario;
    Workload work;
    @Setup(Level.Trial) public void setup() { work = new Workload(scenario); }
    @Setup(Level.Iteration) public void reset() { work.reset(); }
    @Benchmark @OperationsPerInvocation(80)
    public long frame() { return work.cycle(); }
    @TearDown(Level.Iteration) public void check() { work.verify(); }
    @TearDown(Level.Trial) public void close() { work.close(); }
}
