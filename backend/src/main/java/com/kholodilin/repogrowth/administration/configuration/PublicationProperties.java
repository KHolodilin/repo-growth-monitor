package com.kholodilin.repogrowth.administration.configuration;

import com.kholodilin.repogrowth.administration.model.PublicationSettings;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("rgm.publication")
public record PublicationProperties(Duration verificationMaxAge) {
  public PublicationProperties {
    verificationMaxAge = verificationMaxAge == null ? Duration.ofHours(24) : verificationMaxAge;
    if (verificationMaxAge.isNegative() || verificationMaxAge.isZero())
      throw new IllegalArgumentException("Positive verification age required");
  }

  public PublicationSettings toSettings() {
    return new PublicationSettings(verificationMaxAge);
  }
}
