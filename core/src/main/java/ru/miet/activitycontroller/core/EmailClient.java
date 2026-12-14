package ru.miet.activitycontroller.core;

import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.internet.MimeUtility;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

/**
 * Sends e-mails (optionally with a file attached) through an SMTP server.
 *
 * Like Pinger and HardwareQuery, it never throws: check {@link SendResult#success()}.
 * Sending blocks until the server accepts the message (or a timeout hits),
 * so call it from a background thread.
 *
 * The connection details come from AppSettings:
 * {@code new EmailClient(EmailClient.EmailConfig.fromSettings())}.
 * The config is a snapshot, so create a new client after the settings change.
 */
public class EmailClient {

    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 15_000;
    private static final int WRITE_TIMEOUT_MS = 30_000; // attachments can be large

    /** How the connection to the SMTP server is encrypted. Unencrypted is deliberately not offered. */
    public enum Security {
        /** Encrypted from the start; usually port 465. */
        SSL,
        /** Starts plain, then upgrades to TLS (required); usually port 587. */
        STARTTLS
    }

    /**
     * Everything needed to log in to an SMTP server.
     *
     * @param username login, usually the full e-mail address
     * @param password password, or an "app password" for providers with 2FA (Gmail, Yandex, Mail.ru)
     * @param from     sender address; most providers require it to equal the account's own address
     */
    public record EmailConfig(
            String host,
            int port,
            Security security,
            String username,
            String password,
            String from
    ) {
        /** Snapshot of the current email settings. */
        public static EmailConfig fromSettings() {
            return new EmailConfig(
                    AppSettings.getEmailHost(),
                    AppSettings.getEmailPort(),
                    AppSettings.getEmailSecurity(),
                    AppSettings.getEmailUsername(),
                    AppSettings.getEmailPassword(),
                    AppSettings.getEmailFrom()
            );
        }

        /** True if every field needed to connect is filled in. The UI can use this to enable "send". */
        public boolean isComplete() {
            return notBlank(host) && port > 0 && security != null
                    && notBlank(username) && notBlank(password) && notBlank(from);
        }

        private static boolean notBlank(String s) {
            return s != null && !s.isBlank();
        }
    }

    public record SendResult(boolean success, String error) {
        static SendResult ok() {
            return new SendResult(true, "");
        }

        static SendResult failed(String error) {
            return new SendResult(false, error);
        }
    }

    private final EmailConfig config;

    public EmailClient(EmailConfig config) {
        this.config = config;
    }

    /**
     * Sends a text report as the message body, without any attachment.
     *
     * @param to     one or more recipient addresses
     * @param report the report text
     */
    public SendResult sendReport(List<String> to, String subject, String report) {
        return send(to, subject, report, null);
    }

    /**
     * @param to         one or more recipient addresses
     * @param attachment file to attach (e.g. the PDF report), or null for a plain message
     */
    public SendResult send(List<String> to, String subject, String body, Path attachment) {
        if (config == null || !config.isComplete()) {
            return SendResult.failed("Email settings are not filled in");
        }
        if (to == null || to.isEmpty()) {
            return SendResult.failed("No recipients");
        }
        if (attachment != null && !Files.isRegularFile(attachment)) {
            return SendResult.failed("Attachment not found: " + attachment);
        }

        try {
            Session session = Session.getInstance(buildProperties(), new Authenticator() {
                @Override
                protected PasswordAuthentication getPasswordAuthentication() {
                    return new PasswordAuthentication(config.username(), config.password());
                }
            });

            MimeMessage message = new MimeMessage(session);
            message.setFrom(new InternetAddress(config.from()));
            message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(String.join(",", to)));
            message.setSubject(subject, "UTF-8");

            MimeMultipart content = new MimeMultipart();

            MimeBodyPart text = new MimeBodyPart();
            text.setText(body, "UTF-8");
            content.addBodyPart(text);

            if (attachment != null) {
                MimeBodyPart file = new MimeBodyPart();
                file.attachFile(attachment.toFile());
                // Encoded so non-ASCII (e.g. Cyrillic) file names survive
                file.setFileName(MimeUtility.encodeText(attachment.getFileName().toString(), "UTF-8", null));
                content.addBodyPart(file);
            }

            message.setContent(content);
            Transport.send(message);
            return SendResult.ok();

        } catch (AuthenticationFailedException e) {
            return SendResult.failed("Authentication failed (check username and password / app password)");
        } catch (Exception e) {
            return SendResult.failed(String.valueOf(e.getMessage()));
        }
    }

    private Properties buildProperties() {
        Properties props = new Properties();
        props.put("mail.smtp.host", config.host());
        props.put("mail.smtp.port", String.valueOf(config.port()));
        props.put("mail.smtp.auth", "true");

        // Make sure the certificate really belongs to the server we connect to
        props.put("mail.smtp.ssl.checkserveridentity", "true");

        switch (config.security()) {
            case SSL -> props.put("mail.smtp.ssl.enable", "true");
            case STARTTLS -> {
                props.put("mail.smtp.starttls.enable", "true");
                props.put("mail.smtp.starttls.required", "true");
            }
        }

        // Without timeouts a dead server would block the calling thread forever
        props.put("mail.smtp.connectiontimeout", String.valueOf(CONNECT_TIMEOUT_MS));
        props.put("mail.smtp.timeout", String.valueOf(READ_TIMEOUT_MS));
        props.put("mail.smtp.writetimeout", String.valueOf(WRITE_TIMEOUT_MS));
        return props;
    }
}