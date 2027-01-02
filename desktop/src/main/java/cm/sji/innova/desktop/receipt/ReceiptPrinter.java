package cm.sji.innova.desktop.receipt;

import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.util.Optional;

/** Where a receipt is printed. The page uses {@link #SYSTEM}; tests use a pretend printer. */
@FunctionalInterface
public interface ReceiptPrinter {
    /** Sends the receipt. It can take seconds, so never call it on the Swing event thread. */
    @FunctionalInterface
    interface Job { void send() throws PrinterException; }

    /** This computer has no printer, not even one that makes a PDF. */
    final class NoPrinterException extends PrinterException {
        private static final long serialVersionUID = 1L;
        NoPrinterException() { super("No printer is installed"); }
    }

    /**
     * Opens the usual print window, on the Swing event thread.
     *
     * @return the job to send, or empty when the person closed the window
     */
    Optional<Job> ask(ReceiptPage receipt, String name) throws PrinterException;

    /** The printers of this computer. */
    ReceiptPrinter SYSTEM = (receipt, name) -> {
        PrinterJob job = PrinterJob.getPrinterJob();
        if (job.getPrintService() == null) throw new NoPrinterException();
        job.setJobName(name);
        job.setPrintable(receipt, ReceiptPage.fit(job.defaultPage()));
        if (!job.printDialog()) return Optional.empty();
        // Another printer may have been chosen, with another paper.
        job.setPrintable(receipt, ReceiptPage.fit(job.defaultPage()));
        return Optional.of(job::print);
    };
}
