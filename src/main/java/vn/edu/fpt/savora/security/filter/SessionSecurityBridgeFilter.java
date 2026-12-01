package vn.edu.fpt.savora.security.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.enums.UserStatus;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.security.util.SecurityAuthorizationSupport;

import java.io.IOException;

/**
 * Filter chạy bên trong Spring Security chain (không gắn @Component để tránh bị đăng ký trùng ngoài chain):
 * - Đồng bộ HttpSession (userId, roleName) sang SecurityContextHolder cho cơ chế authorizeHttpRequests.
 * - Kiểm tra trạng thái LOCKED/PENDING realtime từ DB trên các request có session (kể cả /api/auth/me).
 */
public class SessionSecurityBridgeFilter extends OncePerRequestFilter {

    private final UserRepository userRepository;

    public SessionSecurityBridgeFilter(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String path = SecurityAuthorizationSupport.normalizeRequestPath(request);

        // Bỏ qua tài nguyên tĩnh thực sự và preflight CORS để tránh query DB dư thừa
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())
                || SecurityAuthorizationSupport.isStaticResourcePath(path)) {
            filterChain.doFilter(request, response);
            return;
        }

        HttpSession session = request.getSession(false);
        Object rawUserId = session != null ? session.getAttribute("userId") : null;

        if (rawUserId instanceof Integer userId) {
            User currentUser = userRepository.findById(userId).orElse(null);
            // Nếu tài khoản bị xóa hoặc bị khóa/chờ duyệt thì thu hồi phiên ngay lập tức
            if (currentUser == null || currentUser.getStatus() != UserStatus.ACTIVE) {
                boolean isLocked = currentUser == null || currentUser.getStatus() == UserStatus.LOCKED;
                SecurityAuthorizationSupport.clearAuthentication(request, session);
                if (SecurityAuthorizationSupport.isApiRequest(path)) {
                    String msg = isLocked
                            ? "Your account has been locked by the Administrator."
                            : "Your account is pending activation.";
                    SecurityAuthorizationSupport.writeJsonResponse(response, HttpServletResponse.SC_FORBIDDEN, msg);
                } else {
                    response.sendRedirect(isLocked ? "/login?locked=true" : "/login?error=pending");
                }
                return;
            }

            String roleName = SecurityAuthorizationSupport.resolvePrimaryRoleName(currentUser, session);
            SecurityAuthorizationSupport.syncSecurityContext(session, currentUser.getEmail(), roleName);
        } else {
            // Chặn tình huống sót SecurityContext khi session không còn đăng nhập
            if (!SecurityAuthorizationSupport.matchesPrefix(path, "/oauth2")
                    && !SecurityAuthorizationSupport.matchesPrefix(path, "/login/oauth2")) {
                SecurityContextHolder.clearContext();
            }
        }

        filterChain.doFilter(request, response);
    }
}
