package pe.axiz.quality.archunit.sample.guarded.domain;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.Random;
import java.util.SplittableRandom;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;
import javax.crypto.Cipher;
import javax.crypto.NoSuchPaddingException;

/**
 * Tiempo ambiental, motores criptográficos directos y aleatoriedad predecible que las reglas deben
 * rechazar.
 */
public class AmbientVariants {

  public Object[] ambientFactories() {
    return new Object[] {
      InstantSource.system(),
      new Date(),
      Calendar.getInstance(),
      new SplittableRandom(),
      ThreadLocalRandom.current(),
      RandomGenerator.getDefault(),
      RandomGenerator.of("L64X128MixRandom"),
      RandomGeneratorFactory.getDefault(),
      RandomGeneratorFactory.of("L64X128MixRandom")
    };
  }

  public LocalDate today() {
    return LocalDate.now(ZoneId.of("America/Lima"));
  }

  public Instant system() {
    return Instant.now(Clock.systemUTC());
  }

  public int draw() {
    return new Random().nextInt(10);
  }

  public byte[] digest(byte[] data) throws NoSuchAlgorithmException {
    return MessageDigest.getInstance("SHA-256").digest(data); // la regla rechaza todo motor directo
  }

  public Cipher cipher() throws NoSuchAlgorithmException, NoSuchPaddingException {
    return Cipher.getInstance("AES/GCM/NoPadding"); // la regla rechaza todo motor directo
  }
}
