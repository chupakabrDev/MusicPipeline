package net.cpmusic.pipe;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class PipeApplication {

    // TODO logs, tests
    //  db for files for first time in volume, after use minio
    //  Recognizer migrate to URI host check instead of regex
    //  recover after restart
	public static void main(String[] args) {
		SpringApplication.run(PipeApplication.class, args);
	}

}
