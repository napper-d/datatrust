package com.example.datatrust.agent;

import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/agent/platform")
public class PlatformController {
    private final PlatformAssistant assistant;
    private final PlatformLaunch launch;

    PlatformController(PlatformAssistant assistant, PlatformLaunch launch) {
        this.assistant=assistant;
        this.launch=launch;
    }

    @PostMapping("/confirm/{ticket}")
    PlatformAssistant.Panel confirm(@PathVariable UUID ticket) {
        return run(launch.confirm(ticket),PlatformAssistant.View.RESULTS);
    }

    @GetMapping("/runs/{id}")
    PlatformAssistant.Panel run(@PathVariable long id, @RequestParam(defaultValue="RESULTS") PlatformAssistant.View view) {
        return assistant.run(id,view,"");
    }

    @GetMapping("/runs/{id}/report")
    ResponseEntity<PlatformAssistant.Report> report(@PathVariable long id) {
        return ResponseEntity.ok().header("Content-Disposition","attachment; filename=datatrust-"+id+".json")
                .body(assistant.report(id));
    }
}
