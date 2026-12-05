package fintrack.web;

/**
 * Checked-lite API exception carrying an HTTP status and a safe client message.
 * Internal exception details are never sent to the browser.
 */
public class ApiException extends RuntimeException {

    private final int status;

    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
