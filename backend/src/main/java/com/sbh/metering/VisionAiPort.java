package com.sbh.metering;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Cổng giao tiếp Vision AI (Adapter Pattern).
 * Tách biệt nhà cung cấp AI (Gemini Vision / OpenAI / Mock) khỏi nghiệp vụ cốt lõi.
 */
public interface VisionAiPort {
    VisionExtractionResult extractMeterReading(UUID imageId, BigDecimal previousReading);

    record VisionExtractionResult(BigDecimal extractedValue, BigDecimal confidence) {
    }
}
