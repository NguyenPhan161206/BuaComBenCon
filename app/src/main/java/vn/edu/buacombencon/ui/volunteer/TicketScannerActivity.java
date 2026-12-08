package vn.edu.buacombencon.ui.volunteer;

import android.content.Intent;
import android.os.Bundle;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;

import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

/** Hosts the QR scanner so MainActivity also works in builds without AndroidX. */
public final class TicketScannerActivity extends ComponentActivity {
    private final ActivityResultLauncher<ScanOptions> scanner = registerForActivityResult(
        new ScanContract(), result -> {
            String contents = result.getContents();
            if (contents != null) {
                setResult(RESULT_OK, new Intent().putExtra("ticket_payload", contents));
            }
            finish();
        }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) return;

        ScanOptions options = new ScanOptions()
            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt("Đưa mã QR nhận suất vào khung")
            .setBeepEnabled(false)
            .setBarcodeImageEnabled(false);
        scanner.launch(options);
    }
}
