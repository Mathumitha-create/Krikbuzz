package com.krikbuzz.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "users")
public class User {
  @Id public String id;
  public String name;
  public String email;
  @Column(unique = true) public String googleSubject;
  public String passwordHash;
  public String role;
  public Instant createdAt = Instant.now();
  public Instant updatedAt = Instant.now();

  public java.util.Map<String, Object> view() {
    return java.util.Map.of("id", id, "name", name, "email", email, "role", role);
  }
}
