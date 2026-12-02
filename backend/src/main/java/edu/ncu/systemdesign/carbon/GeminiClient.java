package edu.ncu.systemdesign.carbon;

public interface GeminiClient {
    boolean enabled();
    String generate(String prompt, boolean json);
}
