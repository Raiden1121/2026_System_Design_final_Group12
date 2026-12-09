package edu.ncu.systemdesign.auth;

import edu.ncu.systemdesign.common.persistence.UpdatedEntity;
import edu.ncu.systemdesign.product.Item;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "users")
public class Member extends UpdatedEntity {
    @Column(nullable = false, unique = true, columnDefinition = "text")
    private String email;
    @Column(nullable = false, columnDefinition = "text")
    private String password;
    @Column(nullable = false, columnDefinition = "text")
    private String name;
    @Column(columnDefinition = "text")
    private String avatar;
    @Column(columnDefinition = "text")
    private String department;
    @Column(name = "student_id", unique = true, columnDefinition = "text")
    private String studentId;
    @Column(columnDefinition = "text")
    private String phone;
    @Column(columnDefinition = "text")
    private String gender;
    @Column(name = "reset_password_token", columnDefinition = "text")
    private String resetPasswordToken;
    @Column(name = "reset_password_expires")
    private Instant resetPasswordExpires;
    @Column(name = "is_verified", nullable = false)
    private boolean verified;
    @Column(name = "verification_token", columnDefinition = "text")
    private String verificationToken;

    public boolean submitListing(Item item) {
        if (item == null) return false;
        item.setSeller(this);
        return true;
    }

    public SellerSummary getSellerSummary() {
        return new SellerSummary(name, department, avatar);
    }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getAvatar() { return avatar; }
    public void setAvatar(String avatar) { this.avatar = avatar; }
    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }
    public String getStudentId() { return studentId; }
    public void setStudentId(String studentId) { this.studentId = studentId; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }
    public String getResetPasswordToken() { return resetPasswordToken; }
    public void setResetPasswordToken(String value) { this.resetPasswordToken = value; }
    public Instant getResetPasswordExpires() { return resetPasswordExpires; }
    public void setResetPasswordExpires(Instant value) { this.resetPasswordExpires = value; }
    public boolean isVerified() { return verified; }
    public void setVerified(boolean verified) { this.verified = verified; }
    public String getVerificationToken() { return verificationToken; }
    public void setVerificationToken(String value) { this.verificationToken = value; }

    public record SellerSummary(String name, String department, String avatar) {}
}
