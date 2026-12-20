package com.paperless.batch;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PaperlessBatchServiceApplication {

	public static void main(String[] args) {
		SpringApplication.run(PaperlessBatchServiceApplication.class, args);
	}

}
