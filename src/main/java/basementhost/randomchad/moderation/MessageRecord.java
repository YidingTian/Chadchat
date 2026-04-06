package basementhost.randomchad.moderation;

// record player messages with timestamp and length for limitation.
public class MessageRecord {
	private final long timestamp;
	private final int length;
	public MessageRecord(long timestamp, int length) {
		this.timestamp = timestamp;
		this.length = length;
	}
	public long getTimestamp() {
		return timestamp;
	}
	public int getLength() {
		return length;
	}
}