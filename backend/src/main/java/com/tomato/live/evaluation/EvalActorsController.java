package com.tomato.live.evaluation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/eval")
@Tag(name = "Evaluation Hooks", description = "Automated evaluation actor provisioning")
public class EvalActorsController {

    private final EvalActorsService evalActorsService;

    public EvalActorsController(EvalActorsService evalActorsService) {
        this.evalActorsService = evalActorsService;
    }

    @PostMapping("/actors")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Provision database-backed riders, restaurants, and customers with JWT tokens")
    public EvalDtos.CreateActorsResponse createActors(@Valid @RequestBody EvalDtos.CreateActorsRequest request) {
        return evalActorsService.createActors(request);
    }
}
