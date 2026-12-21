package net.cpmusic.pipe;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class PipeApplication {

    // TODO logs, tests
	public static void main(String[] args) {
		SpringApplication.run(PipeApplication.class, args);
		System.setProperty("jsoup.useHttpClient", "false"); // JSOUP на все приложение
	}

}
