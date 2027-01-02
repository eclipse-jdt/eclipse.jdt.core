package records;

public record GenericRecord<T>(int a, T b) {
	public <U> U convert(U u) {
		return u;
	}
}
