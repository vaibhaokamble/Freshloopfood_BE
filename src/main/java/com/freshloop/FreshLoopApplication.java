package com.freshloop;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class FreshLoopApplication {

	public static void main(String[] args) {
		SpringApplication.run(FreshLoopApplication.class, args);
	}

}
