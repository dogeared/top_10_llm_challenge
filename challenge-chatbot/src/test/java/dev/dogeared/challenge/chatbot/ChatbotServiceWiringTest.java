package dev.dogeared.challenge.chatbot;

import dev.dogeared.challenge.chatbot.data.DataSources;
import dev.dogeared.service.EventService;
import dev.dogeared.service.TokenService;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The other service tests construct {@link ChatbotService} by hand, which is how a missing bean
 * (DataSources) once got through to a failed app start. This one lets Spring do the wiring.
 */
class ChatbotServiceWiringTest {

    @Test
    void springCanWireTheServiceFromComponentScannedBeans() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(TokenService.class, () -> mock(TokenService.class));
            context.registerBean(EventService.class, () -> mock(EventService.class));
            context.registerBean(ChatTranscriptRecorder.class, () -> mock(ChatTranscriptRecorder.class));
            // Scan only the lookup package (the part that was missing a @Component); scanning the whole
            // chatbot package would also pull in the test application's auto-configuration.
            context.scan("dev.dogeared.challenge.chatbot.data");
            context.register(ChatbotService.class);
            context.refresh();

            assertThat(context.getBean(ChatbotService.class)).isNotNull();
            assertThat(context.getBean(DataSources.class)).isNotNull();
        }
    }
}
