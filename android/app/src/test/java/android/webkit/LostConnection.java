package android.webkit;

/** What a WebView reports with no network. In this package because the SDK hides the constructor. */
public class LostConnection extends WebResourceError {

    @Override
    public int getErrorCode() {
        return WebViewClient.ERROR_HOST_LOOKUP;
    }

    @Override
    public CharSequence getDescription() {
        return "net::ERR_INTERNET_DISCONNECTED";
    }
}
