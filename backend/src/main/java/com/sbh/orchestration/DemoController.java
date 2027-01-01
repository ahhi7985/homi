package com.sbh.orchestration;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST Controller công khai cho nút "Dùng thử nhanh 1-Click" của Nhà tuyển dụng.
 */
@RestController
@RequestMapping("/api/v1/demo")
public class DemoController {

    private final RecruiterDemoUseCase demoUseCase;

    public DemoController(RecruiterDemoUseCase demoUseCase) {
        this.demoUseCase = demoUseCase;
    }

    @PostMapping("/start-landlord")
    @ResponseStatus(HttpStatus.CREATED)
    public RecruiterDemoUseCase.DemoSessionResponse startLandlordDemo(
            @RequestHeader(value = "User-Agent", defaultValue = "recruiter-demo") String userAgent) {
        return demoUseCase.startLandlordDemo(userAgent);
    }
}
