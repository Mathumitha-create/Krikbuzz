package com.krikbuzz.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "matches")
public class Match {
  @Id public String id;
  public String name;
  public String status;
  public String currentCycleId;
  public long lastSequence;

  @Column(columnDefinition = "text")
  public String state;

  public Instant createdAt = Instant.now();
  public Instant updatedAt = Instant.now();
}
