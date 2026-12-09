package edu.ncu.systemdesign.auth;

public final class AuthDtos {
    private AuthDtos() {}

    public record Register(String email, String password, String name, String studentId,
            String department, String phone, String gender, String avatar) {}
    public record Credentials(String email, String password) {}
    public record Email(String email) {}
    public record Token(String token) {}
    public record Reset(String token, String newPassword) {}
    public record Message(String message) {}
    public record UserView(int id, String name, String email, String department, String avatar,
            String studentId, String phone, String gender) {
        public static UserView from(Member user) {
            return new UserView(user.getId(), user.getName(), user.getEmail(), user.getDepartment(),
                    user.getAvatar(), user.getStudentId(), user.getPhone(), user.getGender());
        }
    }
    public record LoginResult(String token, UserView user) {}
    public record PublicUserView(int id, String name, String department, String avatar,
            double rating, int reviewCount) {
        public static PublicUserView from(Member user) {
            return new PublicUserView(user.getId(), user.getName(), user.getDepartment(), user.getAvatar(), 4.8, 12);
        }
    }
}
