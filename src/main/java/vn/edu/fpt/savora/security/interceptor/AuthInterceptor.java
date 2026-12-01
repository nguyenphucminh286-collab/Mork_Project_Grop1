package vn.edu.fpt.savora.security.interceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.enums.UserStatus;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.security.util.SecurityAuthorizationSupport;
import vn.edu.fpt.savora.service.UserActivityTrackingService;

import java.io.IOException;

/**
 * Interceptor kiểm tra đăng nhập và phân quyền RBAC ở tầng Spring MVC
 * (bảo vệ song song với SecurityConfig, không bỏ qua theo đuôi mở rộng .css/.js/.png).
 */
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private final UserActivityTrackingService userActivityTrackingService;
    private final UserRepository userRepository;

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse resp, Object handler) throws IOException {
        String path = SecurityAuthorizationSupport.normalizeRequestPath(req);

        // Chỉ cho qua CORS preflight và tài nguyên tĩnh thực sự trong thư mục /assets, /components, /public, /favicon.ico
        if ("OPTIONS".equalsIgnoreCase(req.getMethod())
                || SecurityAuthorizationSupport.isStaticResourcePath(path)) {
            return true;
        }

        HttpSession session = req.getSession(false);
        Integer userId = session != null && session.getAttribute("userId") instanceof Integer uid ? uid : null;

        User currentUser = null;
        if (userId != null) {
            currentUser = userRepository.findById(userId).orElse(null);
            if (currentUser == null || currentUser.getStatus() != UserStatus.ACTIVE) {
                boolean isLocked = currentUser == null || currentUser.getStatus() == UserStatus.LOCKED;
                SecurityAuthorizationSupport.clearAuthentication(req, session);
                if (SecurityAuthorizationSupport.isApiRequest(path)) {
                    String msg = isLocked
                            ? "Your account has been locked by the Administrator."
                            : "Your account is pending activation.";
                    SecurityAuthorizationSupport.writeJsonResponse(resp, HttpServletResponse.SC_FORBIDDEN, msg);
                } else {
                    resp.sendRedirect(isLocked ? "/login?locked=true" : "/login?error=pending");
                }
                return false;
            }
        }

        String roleName = userId != null
                ? SecurityAuthorizationSupport.resolvePrimaryRoleName(currentUser, session)
                : null;

        // 1. Khu vực quản trị (/admin, /admin/**, /api/admin, /api/admin/**): chỉ ADMIN
        if (SecurityAuthorizationSupport.matchesPrefix(path, "/admin")
                || SecurityAuthorizationSupport.matchesPrefix(path, "/api/admin")) {
            if (userId == null) {
                return handleUnauthorized(req, resp, path);
            }
            if (!"ADMIN".equals(roleName)) {
                return handleForbidden(req, resp, path);
            }
        }

        // 2. Phân hệ Bếp KDS (/chef, /staff/kitchen, /api/staff/kitchen): chỉ CHEF hoặc ADMIN (chặn STAFF)
        if (SecurityAuthorizationSupport.matchesPrefix(path, "/chef")
                || SecurityAuthorizationSupport.matchesPrefix(path, "/staff/kitchen")
                || SecurityAuthorizationSupport.matchesPrefix(path, "/api/staff/kitchen")) {
            if (userId == null) {
                return handleUnauthorized(req, resp, path);
            }
            if (!"CHEF".equals(roleName) && !"ADMIN".equals(roleName)) {
                return handleForbidden(req, resp, path);
            }
        } else if (SecurityAuthorizationSupport.matchesPrefix(path, "/staff/profile")
                || SecurityAuthorizationSupport.matchesPrefix(path, "/api/staff/profile")) {
            // 3. Hồ sơ nhân viên dùng chung cho STAFF, CHEF, ADMIN (chặn CUSTOMER)
            if (userId == null) {
                return handleUnauthorized(req, resp, path);
            }
            if (!"STAFF".equals(roleName) && !"CHEF".equals(roleName) && !"ADMIN".equals(roleName)) {
                return handleForbidden(req, resp, path);
            }
        } else if (SecurityAuthorizationSupport.matchesPrefix(path, "/staff")
                || SecurityAuthorizationSupport.matchesPrefix(path, "/api/staff")) {
            // 4. Phân hệ Phục vụ & Thu ngân (/staff, /staff/tables, /api/staff/tables/**, /api/staff/order-items/**): chỉ STAFF hoặc ADMIN
            if (userId == null) {
                return handleUnauthorized(req, resp, path);
            }
            if (!"STAFF".equals(roleName) && !"ADMIN".equals(roleName)) {
                return handleForbidden(req, resp, path);
            }
        }

        // 5. Khu vực khách hàng (/customer, /api/customer): yêu cầu đã đăng nhập
        if (SecurityAuthorizationSupport.matchesPrefix(path, "/customer")
                || SecurityAuthorizationSupport.matchesPrefix(path, "/api/customer")) {
            if (userId == null) {
                return handleUnauthorized(req, resp, path);
            }
        }

        // 6. Ghi nhận nhật ký điều hướng trang cho Admin Tracking Dashboard
        userActivityTrackingService.recordPageNavigation(req);

        return true;
    }

    private boolean handleUnauthorized(HttpServletRequest req, HttpServletResponse resp, String path) throws IOException {
        if (SecurityAuthorizationSupport.isApiRequest(path)) {
            SecurityAuthorizationSupport.writeJsonResponse(
                    resp, HttpServletResponse.SC_UNAUTHORIZED, "Please sign in to continue.");
        } else {
            resp.sendRedirect("/login");
        }
        return false;
    }

    private boolean handleForbidden(HttpServletRequest req, HttpServletResponse resp, String path) throws IOException {
        if (SecurityAuthorizationSupport.isApiRequest(path)) {
            SecurityAuthorizationSupport.writeJsonResponse(
                    resp, HttpServletResponse.SC_FORBIDDEN, "You do not have permission to access this resource.");
        } else {
            resp.sendRedirect("/home");
        }
        return false;
    }
}
