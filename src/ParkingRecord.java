package src;
import java.time.Instant;

public class ParkingRecord {
    private Instant enter;
    private Instant out;

    public ParkingRecord(Instant enter) {
        this.enter = enter;
    }
    
    public Instant getEnter() {
        return enter;
    }

    public Instant getOut() {
        return out;
    }

    public void setOut(Instant out) {
        this.out = out;

    }
}
