package edu.ncu.systemdesign.chat;

import edu.ncu.systemdesign.auth.User;
import edu.ncu.systemdesign.common.persistence.UpdatedEntity;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;

import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "chats")
public class Chat extends UpdatedEntity {
    @ManyToMany
    @JoinTable(name = "chat_participants", joinColumns = @JoinColumn(name = "chat_id"),
            inverseJoinColumns = @JoinColumn(name = "user_id"))
    private Set<User> participants = new HashSet<>();

    @ManyToMany
    @JoinTable(name = "chat_deleted_by", joinColumns = @JoinColumn(name = "chat_id"),
            inverseJoinColumns = @JoinColumn(name = "user_id"))
    private Set<User> deletedBy = new HashSet<>();

    public Set<User> getParticipants() { return participants; }
    public Set<User> getDeletedBy() { return deletedBy; }
}
