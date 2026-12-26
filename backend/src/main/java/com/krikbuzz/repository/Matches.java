package com.krikbuzz.repository;

import com.krikbuzz.entity.Match;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;

public interface Matches extends JpaRepository<Match, String> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select m from Match m where m.id=:id")
  Optional<Match> locked(String id);
}
