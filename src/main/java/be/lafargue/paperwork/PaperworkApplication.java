package be.lafargue.paperwork;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class PaperworkApplication {

  public static void main(String[] args) {
    SpringApplication.run(PaperworkApplication.class, args);
  }
}
