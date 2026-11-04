import java.time.LocalDateTime;

public class ParkingRecord {
    private LocalDateTime enter;
    private LocalDateTime out;

    public ParkingRecord(LocalDateTime enter) {
        this.enter = enter;
    }
    
    public LocalDateTime getEnter() {
        return enter;
    }

    public LocalDateTime getOut() {
        return out;
    }

    public void setOut(LocalDateTime out) {
        this.out = out;

    }
}
