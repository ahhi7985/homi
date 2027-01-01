package com.sbh.metering;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Adapter mặc định cho môi trường phát triển/kiểm thử (giả lập kết quả đọc AI).
 * Khi lên Production chỉ cần thay bằng Adapter gọi Gemini Vision API mà không sửa Service.
 */
@Component
public class DefaultVisionAiAdapter implements VisionAiPort {

    @Override
    public VisionExtractionResult extractMeterReading(UUID imageId, BigDecimal previousReading) {
        return new VisionExtractionResult(previousReading.add(new BigDecimal("120.000")), new BigDecimal("0.980"));
    }
}
