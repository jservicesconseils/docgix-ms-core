package ca.docgix.core.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sesv2.SesV2Client;

@Configuration
public class EmailConfig {

    private static final Logger LOG = LoggerFactory.getLogger(EmailConfig.class);

    @Bean
    public Mailer mailer(EmailProperties properties) {
        if (properties.from().isBlank()) {
            return (to, subject, text) -> LOG.info("Courriel pour {} : {}\n{}", to, subject, text);
        }
        SesV2Client ses = SesV2Client.builder().region(Region.of(properties.region())).build();
        return (to, subject, text) -> ses.sendEmail(email -> email.fromEmailAddress(properties.from())
                .destination(destination -> destination.toAddresses(to))
                .content(content -> content.simple(message -> message
                        .subject(part -> part.data(subject).charset("UTF-8"))
                        .body(body -> body.text(part -> part.data(text).charset("UTF-8"))))));
    }
}
