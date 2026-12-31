package salve.core.tasks;
public final class ResearchReceiptDeviceFixture {
    public static ResearchReceipt evidence() {
        ResearchReceipt receipt = new ResearchReceipt(); receipt.status = "ANSWERED";
        receipt.answer = "Información recuperada [1].\n[1] https://example.org/topic";
        receipt.sources.add(new ResearchReceipt.Source("https://example.org/topic", "Extracto de la fuente"));
        receipt.providers.add("SYNTHESIZE: dolphin-3b · SUCCESS · 150 ms");
        return receipt;
    }
}
