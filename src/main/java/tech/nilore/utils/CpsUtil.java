package tech.nilore.utils;

import java.util.Random;

public final class CpsUtil {
   private static final Random RANDOM = new Random();

   public static long toDelayMs(String mode, double cps) {
      if (mode.equals("DBC")) {
         return (long)(500.0 / cps + randomDouble(-50.0, 50.0));
      }
      return (long)(1000.0 / cps + randomDouble(-25.0, 25.0));
   }

   public static long toDelayMs(double cps) {
      return (long)(1000.0 / cps);
   }

   public static long toDelayMsWithJitter(double cps, double jitter) {
      double baseDelay = 1000.0 / cps;
      return (long)(baseDelay + randomDouble(-jitter, jitter));
   }

   private static double randomDouble(double min, double max) {
      return min >= max ? min : RANDOM.nextDouble() * (max - min) + min;
   }

   private CpsUtil() {
   }
}
