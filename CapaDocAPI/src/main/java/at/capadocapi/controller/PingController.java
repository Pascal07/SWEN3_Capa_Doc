package at.capadocapi.controller;

import at.capadocapi.model.dto.PingResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;

@Slf4j
@RestController
@RequestMapping("/api/ping")
public class PingController {

    @GetMapping
    public ResponseEntity<PingResponse> ping() {
        log.debug("Health ping requested");
        PingResponse response = new PingResponse("OK", "CapaDocAPI is running", LocalDateTime.now());
        return ResponseEntity.ok(response);
    }
}
