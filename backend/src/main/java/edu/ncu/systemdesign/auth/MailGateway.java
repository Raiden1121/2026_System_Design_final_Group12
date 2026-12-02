package edu.ncu.systemdesign.auth;

public interface MailGateway {
    default void ensureReady() {}
    void sendVerification(String email, String link);
    void sendPasswordReset(String email, String link);
}
