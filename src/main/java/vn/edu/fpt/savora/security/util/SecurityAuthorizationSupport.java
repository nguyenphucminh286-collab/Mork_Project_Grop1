package vn.edu.fpt.savora.security.util;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import vn.edu.fpt.savora.dto.response.AuthUserResponse;
import vn.edu.fpt.savora.entity.Role;
import vn.edu.fpt.savora.entity.User;

import java.io.IOException;
import java.util.List;
import java.util.Set;

/**
 * Tiện ích dùng chung cho SecurityFilterChain và AuthInterceptor để chuẩn hóa đường dẫn,
 * đồng bộ phiên đăng nhập với Spring SecurityContext và kiểm tra vai trò (RBAC) nhất quán.
 */
public final class SecurityAuthorizationSupport {

    private SecurityAuthorizationSupport() {
    }

    /**
     * Chuẩn hóa URI để chặn các biến thể như //admin, /admin/, /admin;jsessionid=... hoặc thiếu contextPath.
     */
    public static String normalizeRequestPath(HttpServletRequest req) {
        if (req == null) {
            return "/";
        }
        String uri = req.getRequestURI();
        if (uri == null || uri.isBlank()) {
            return "/";
        }
        String contextPath = req.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            uri = uri.substring(contextPath.length());
        }
        // Loại bỏ matrix parameter kiểu /admin;foo.css
        int semiIndex = uri.indexOf(';');
        if (semiIndex >= 0) {
            uri = uri.substring(0, semiIndex);
        }
        // Thu gọn nhiều dấu '/' liên tiếp về '/'
        while (uri.contains("//")) {
            uri = uri.replace("//", "/");
        }
        if (uri.isEmpty()) {
            return "/";
        }
        if (uri.length() > 1 && uri.endsWith("/")) {
            uri = uri.substring(0, uri.length() - 1);
        }
        return uri;
    }

    /**
     * Kiểm tra đường dẫn khớp chính xác prefix hoặc là nhánh con bên dưới (ví dụ /admin và /admin/dashboard).
     */
    public static boolean matchesPrefix(String normalizedPath, String prefix) {
        return normalizedPath.equals(prefix) || normalizedPath.startsWith(prefix + "/");
    }

    /**
     * Chỉ cho qua tài nguyên tĩnh thực sự theo thư mục cố định, KHÔNG cho qua theo đuôi mở rộng .css/.js/.png.
     */
    public static boolean isStaticResourcePath(String normalizedPath) {
        return "/favicon.ico".equals(normalizedPath)
                || matchesPrefix(normalizedPath, "/assets")
                || matchesPrefix(normalizedPath, "/components")
                || matchesPrefix(normalizedPath, "/public");
    }

    public static boolean isApiRequest(String normalizedPath) {
        return matchesPrefix(normalizedPath, "/api");
    }

    /**
     * Xác định vai trò chuẩn (ADMIN / STAFF / CHEF / CUSTOMER) ưu tiên từ DB User, dự phòng từ session.
     */
    public static String resolvePrimaryRoleName(User dbUser, HttpSession session) {
        if (dbUser != null && dbUser.getRoles() != null && !dbUser.getRoles().isEmpty()) {
            String fromDb = resolveFromRoleSet(dbUser.getRoles());
            if (fromDb != null) {
                return fromDb;
            }
        }
        if (session != null) {
            Object roleNameAttr = session.getAttribute("roleName");
            if (roleNameAttr != null) {
                String normalized = normalizeRoleName(String.valueOf(roleNameAttr));
                if (normalized != null) {
                    return normalized;
                }
            }
            Object roleIdAttr = session.getAttribute("roleId");
            if (roleIdAttr instanceof Number n) {
                return roleNameFromId(n.intValue());
            }
        }
        return "CUSTOMER";
    }

    private static String resolveFromRoleSet(Set<Role> roles) {
        // Ưu tiên kiểm tra theo roleName để không phụ thuộc ID số cố định hay thứ tự HashSet
        for (Role r : roles) {
            if ("ADMIN".equalsIgnoreCase(r.getRoleName())) return "ADMIN";
        }
        for (Role r : roles) {
            if ("STAFF".equalsIgnoreCase(r.getRoleName())) return "STAFF";
        }
        for (Role r : roles) {
            if ("CHEF".equalsIgnoreCase(r.getRoleName())) return "CHEF";
        }
        for (Role r : roles) {
            if ("CUSTOMER".equalsIgnoreCase(r.getRoleName())) return "CUSTOMER";
        }
        for (Role r : roles) {
            String byId = roleNameFromId(r.getRoleId());
            if (byId != null) return byId;
        }
        return null;
    }

    public static String normalizeRoleName(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String upper = raw.trim().toUpperCase();
        if (upper.startsWith("ROLE_")) {
            upper = upper.substring(5);
        }
        return switch (upper) {
            case "ADMIN", "STAFF", "CHEF", "CUSTOMER" -> upper;
            default -> null;
        };
    }

    public static String roleNameFromId(Integer roleId) {
        if (roleId == null) return null;
        return switch (roleId) {
            case 1 -> "ADMIN";
            case 2 -> "CUSTOMER";
            case 3 -> "STAFF";
            case 4 -> "CHEF";
            default -> null;
        };
    }

    public static int roleIdFromName(String roleName) {
        String normalized = normalizeRoleName(roleName);
        if (normalized == null) return 2;
        return switch (normalized) {
            case "ADMIN" -> 1;
            case "STAFF" -> 3;
            case "CHEF" -> 4;
            default -> 2;
        };
    }

    /**
     * Đồng bộ thông tin đăng nhập vào cả HttpSession lẫn Spring SecurityContext, đồng thời xoay session ID chống session fixation.
     */
    public static void establishAuthenticatedSession(
            HttpServletRequest request,
            HttpSession session,
            AuthUserResponse authUser
    ) {
        HttpSession activeSession = session;
        if (request != null) {
            if (request.getSession(false) != null) {
                request.changeSessionId();
                activeSession = request.getSession(false);
            } else {
                activeSession = request.getSession(true);
            }
        }
        if (activeSession == null || authUser == null) {
            return;
        }

        String roleName = normalizeRoleName(authUser.getRoleName());
        if (roleName == null) {
            roleName = roleNameFromId(authUser.getRoleId());
        }
        if (roleName == null) {
            roleName = "CUSTOMER";
        }
        Integer roleId = authUser.getRoleId() != null ? authUser.getRoleId() : roleIdFromName(roleName);

        activeSession.setAttribute("userId", authUser.getUserId());
        activeSession.setAttribute("roleId", roleId);
        activeSession.setAttribute("roleName", roleName);
        activeSession.setAttribute("fullName", authUser.getFullName());
        activeSession.setAttribute("authUser", authUser);

        String principal = authUser.getEmail() != null && !authUser.getEmail().isBlank()
                ? authUser.getEmail()
                : String.valueOf(authUser.getUserId());
        syncSecurityContext(activeSession, principal, roleName);
    }

    public static void syncSecurityContext(HttpSession session, Object principal, String roleName) {
        String normalized = normalizeRoleName(roleName);
        if (normalized == null) {
            normalized = "CUSTOMER";
        }
        UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                principal,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + normalized))
        );
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authToken);
        SecurityContextHolder.setContext(context);
        if (session != null) {
            session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        }
    }

    public static void clearAuthentication(HttpServletRequest request, HttpSession session) {
        SecurityContextHolder.clearContext();
        HttpSession target = session != null ? session : (request != null ? request.getSession(false) : null);
        if (target != null) {
            try {
                target.invalidate();
            } catch (IllegalStateException ignored) {
            }
        }
    }

    public static void writeJsonResponse(HttpServletResponse resp, int status, String message) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json;charset=UTF-8");
        resp.getWriter().write("{\"success\":false,\"message\":\"" + escapeJson(message) + "\",\"data\":null}");
    }

    private static String escapeJson(String input) {
        if (input == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length() + 8);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
