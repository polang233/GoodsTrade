package cc.sbsj.polang.goodstrade.hook.economy;

public final class EconomyTransactionResult {
    private final boolean success;
    private final boolean outcomeUnknown;
    private final String errorMessage;

    private EconomyTransactionResult(boolean success, boolean outcomeUnknown, String errorMessage) {
        this.success = success;
        this.outcomeUnknown = outcomeUnknown;
        this.errorMessage = errorMessage == null ? "" : errorMessage;
    }

    public static EconomyTransactionResult success() {
        return new EconomyTransactionResult(true, false, "");
    }

    public static EconomyTransactionResult failure(String errorMessage) {
        return new EconomyTransactionResult(false, false, errorMessage);
    }

    public static EconomyTransactionResult unknown(String errorMessage) {
        return new EconomyTransactionResult(false, true, errorMessage);
    }

    public boolean isSuccess() {
        return success;
    }

    public boolean isOutcomeUnknown() {
        return outcomeUnknown;
    }

    public String getErrorMessage() {
        return errorMessage;
    }
}
