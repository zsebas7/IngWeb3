package ar.com.gaslogix.config;

import java.util.concurrent.Executor;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Habilita @Async: los métodos anotados corren en otro hilo y quien los llama no espera a que terminen. Lo usa el
 * mail de alarma para no demorar la lectura del caudalímetro.
 *
 * Pool propio para el mail: como el WebSocket ya registra sus ejecutores, Spring no arma el de por defecto y @Async
 * crearía un hilo nuevo por cada tarea, sin límite. Con este pool hay como mucho 2 hilos mandando mails y el resto
 * espera en la cola.
 */
@Configuration
@EnableAsync
public class AsyncConfig {

	public static final String EJECUTOR_MAIL = "ejecutorMail";

	@Bean(name = EJECUTOR_MAIL)
	public Executor ejecutorMail() {
		ThreadPoolTaskExecutor ejecutor = new ThreadPoolTaskExecutor();
		ejecutor.setCorePoolSize(1);
		ejecutor.setMaxPoolSize(2);
		ejecutor.setQueueCapacity(100);
		ejecutor.setThreadNamePrefix("mail-");
		ejecutor.initialize();
		return ejecutor;
	}
}
