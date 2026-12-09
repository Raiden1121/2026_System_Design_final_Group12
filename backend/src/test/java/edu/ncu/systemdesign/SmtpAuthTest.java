package edu.ncu.systemdesign;

import edu.ncu.systemdesign.auth.MemberRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.jwt-secret=testing-only-secret-with-32-characters")
@AutoConfigureMockMvc
class SmtpAuthTest {
    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final FakeSmtp SMTP = startSmtp();

    private static EmbeddedPostgres startPostgres() {
        try { return EmbeddedPostgres.builder().start(); }
        catch (IOException error) { throw new IllegalStateException(error); }
    }

    private static FakeSmtp startSmtp() {
        try { return new FakeSmtp(); }
        catch (IOException error) { throw new IllegalStateException(error); }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("app.smtp.host", () -> "127.0.0.1");
        registry.add("app.smtp.port", SMTP::port);
        registry.add("app.smtp.from", () -> "noreply@example.invalid");
        registry.add("app.smtp.starttls", () -> "false");
    }

    @AfterAll
    static void close() throws IOException {
        SMTP.close();
        POSTGRES.close();
    }

    @Autowired MockMvc mvc;
    @Autowired MemberRepository users;

    @Test
    void registrationAndResetSendLinksThroughConfiguredSmtpServer() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"smtp@example.invalid","password":"secret12","name":"郵件測試","studentId":"777777777"}
                """)).andExpect(status().isCreated());
        String verification = SMTP.nextMessage();
        assertThat(verification).contains("To: smtp@example.invalid")
                .contains("http://localhost:5173/#verify-email=");
        assertThat(users.findByEmail("smtp@example.invalid").orElseThrow().getVerificationToken()).isNotBlank();

        mvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"smtp@example.invalid\"}"))
                .andExpect(status().isOk());
        String reset = SMTP.nextMessage();
        assertThat(reset).contains("To: smtp@example.invalid")
                .contains("http://localhost:5173/#reset-password=");
        assertThat(SMTP.error).isNull();
    }

    static class FakeSmtp implements AutoCloseable {
        private final ServerSocket server;
        private final Thread worker;
        private final LinkedBlockingQueue<String> messages = new LinkedBlockingQueue<>();
        private volatile Throwable error;

        FakeSmtp() throws IOException {
            server = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
            worker = new Thread(this::serve, "fake-smtp");
            worker.setDaemon(true);
            worker.start();
        }

        int port() { return server.getLocalPort(); }

        String nextMessage() throws InterruptedException {
            String message = messages.poll(5, TimeUnit.SECONDS);
            assertThat(message).as("SMTP message").isNotNull();
            return message;
        }

        private void serve() {
            try {
                while (!server.isClosed()) {
                    try (Socket connection = server.accept()) {
                        connection.setSoTimeout(5000);
                        BufferedReader input = new BufferedReader(new InputStreamReader(
                                connection.getInputStream(), StandardCharsets.UTF_8));
                        OutputStreamWriter output = new OutputStreamWriter(
                                connection.getOutputStream(), StandardCharsets.UTF_8);
                        reply(output, "220 fake.local ESMTP");
                        StringBuilder data = null;
                        String line;
                        while ((line = input.readLine()) != null) {
                            if (data != null) {
                                if (line.equals(".")) {
                                    messages.add(data.toString());
                                    data = null;
                                    reply(output, "250 accepted");
                                } else {
                                    data.append(line).append('\n');
                                }
                            } else if (line.startsWith("EHLO") || line.startsWith("HELO")) {
                                reply(output, "250 fake.local");
                            } else if (line.startsWith("MAIL FROM") || line.startsWith("RCPT TO")
                                    || line.startsWith("RSET")) {
                                reply(output, "250 accepted");
                            } else if (line.equals("DATA")) {
                                reply(output, "354 end with .");
                                data = new StringBuilder();
                            } else if (line.equals("QUIT")) {
                                reply(output, "221 bye");
                                break;
                            } else {
                                reply(output, "500 unsupported");
                            }
                        }
                    }
                }
            } catch (IOException exception) {
                if (!server.isClosed()) error = exception;
            }
        }

        private void reply(OutputStreamWriter output, String message) throws IOException {
            output.write(message + "\r\n");
            output.flush();
        }

        @Override public void close() throws IOException {
            server.close();
            try { worker.join(2000); }
            catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
        }
    }
}
