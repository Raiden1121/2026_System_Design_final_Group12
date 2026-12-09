package edu.ncu.systemdesign.chat;

import edu.ncu.systemdesign.auth.Member;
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
    private Set<Member> participants = new HashSet<>();

    @ManyToMany
    @JoinTable(name = "chat_deleted_by", joinColumns = @JoinColumn(name = "chat_id"),
            inverseJoinColumns = @JoinColumn(name = "user_id"))
    private Set<Member> deletedBy = new HashSet<>();

    public Set<Member> getParticipants() { return participants; }
    public Set<Member> getDeletedBy() { return deletedBy; }
}
