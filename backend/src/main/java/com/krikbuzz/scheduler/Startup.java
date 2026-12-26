package com.krikbuzz.scheduler;

import com.krikbuzz.repository.Users;
import com.krikbuzz.service.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class Startup implements ApplicationRunner {
  private final MatchService m;
  private final AuthService a;
  private final Users users;

  @Value("${app.admin-email}")
  String email;

  @Value("${app.admin-password}")
  String password;

  public Startup(MatchService m, AuthService a, Users u) {
    this.m = m;
    this.a = a;
    users = u;
  }

  public void run(ApplicationArguments args) {
    m.initialize();
    if (!email.isBlank() && users.findByEmail(email.trim().toLowerCase()).isEmpty())
      try {
        a.create("Administrator", email, password, "ADMIN");
      } catch (com.krikbuzz.exception.Problem
          | org.springframework.dao.DataIntegrityViolationException e) {
        if (users.findByEmail(email.trim().toLowerCase()).isEmpty()) throw e;
      }
  }
}
