package com.tomato.live;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

class TomatoLiveApplicationTest {

    @Test
    void mainInvokesSpringApplicationRun() {
        ConfigurableApplicationContext context =
                mock(ConfigurableApplicationContext.class);

        try (MockedStatic<SpringApplication> springApplication =
                     mockStatic(SpringApplication.class)) {

            springApplication
                    .when(() -> SpringApplication.run(TomatoLiveApplication.class, new String[0]))
                    .thenReturn(context);

            TomatoLiveApplication.main(new String[0]);

            springApplication.verify(
                    () -> SpringApplication.run(TomatoLiveApplication.class, new String[0])
            );

            assertNotNull(context);
        }
    }
}