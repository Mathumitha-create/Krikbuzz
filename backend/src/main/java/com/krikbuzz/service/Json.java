package com.krikbuzz.service;

import com.fasterxml.jackson.databind.*;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class Json {
  public final ObjectMapper mapper;

  public Json(ObjectMapper m) {
    mapper = m;
  }

  public String write(Object v) {
    try {
      return mapper.writeValueAsString(v);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  public <T> T read(String s, Class<T> t) {
    try {
      return mapper.readValue(s, t);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  @SuppressWarnings("unchecked")
  public Map<String, Object> object(String s) {
    return read(s, Map.class);
  }
}
