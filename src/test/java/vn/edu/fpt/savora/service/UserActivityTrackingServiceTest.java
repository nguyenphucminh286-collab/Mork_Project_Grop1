package vn.edu.fpt.savora.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import vn.edu.fpt.savora.entity.UserActivityLog;
import vn.edu.fpt.savora.repository.UserActivityLogRepository;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Kiểm thử VĐ-SEC-03 ở tầng tracking backend:
 * X-Forwarded-For / CF-IPCity giả mạo chứa payload HTML/XSS bị loại bỏ trước khi lưu DB.
 */
@ExtendWith(MockitoExtension.class)
class UserActivityTrackingServiceTest {

    @Mock
    private UserActivityLogRepository userActivityLogRepository;

    @InjectMocks
    private UserActivityTrackingService trackingService;

    @Test
    void spoofedXForwardedForAndCfCityXssHeadersAreRejected() {
        when(userActivityLogRepository.count()).thenReturn(1L);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/home");
        req.setRemoteAddr("127.0.0.1");
        req.addHeader("X-Forwarded-For", "<img src=x onerror=alert(1)>");
        req.addHeader("CF-IPCity", "<script>alert(document.domain)</script>");
        req.addHeader("CF-IPCountry", "VN<svg>");

        trackingService.recordPageNavigation(req);

        ArgumentCaptor<UserActivityLog> captor = ArgumentCaptor.forClass(UserActivityLog.class);
        verify(userActivityLogRepository).save(captor.capture());

        UserActivityLog saved = captor.getValue();
        assertEquals("127.0.0.1", saved.getIpAddress());
        assertFalse(saved.getLocation().contains("<"));
        assertFalse(saved.getLocation().contains(">"));
        assertFalse(saved.getLocation().contains("script"));
        assertEquals("Hoa Lac Hi-Tech Park, Hanoi, VN (Local Network)", saved.getLocation());
    }

    @Test
    void validProxyIpAndCleanCloudflareCityAreAcceptedSafely() {
        when(userActivityLogRepository.count()).thenReturn(1L);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/contact");
        req.setRemoteAddr("10.0.0.2");
        req.addHeader("X-Forwarded-For", "14.162.145.28, 10.0.0.1");
        req.addHeader("CF-IPCity", "Hanoi");
        req.addHeader("CF-IPCountry", "vn");

        trackingService.recordPageNavigation(req);

        ArgumentCaptor<UserActivityLog> captor = ArgumentCaptor.forClass(UserActivityLog.class);
        verify(userActivityLogRepository).save(captor.capture());

        UserActivityLog saved = captor.getValue();
        assertEquals("14.162.145.28", saved.getIpAddress());
        assertEquals("Hanoi, VN", saved.getLocation());
    }
}
