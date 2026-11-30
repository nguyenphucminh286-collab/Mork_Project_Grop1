package vn.edu.fpt.savora.controller.auth;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import vn.edu.fpt.savora.dto.request.LoginRequest;
import vn.edu.fpt.savora.dto.request.RegisterRequest;
import vn.edu.fpt.savora.dto.response.AuthUserResponse;
import vn.edu.fpt.savora.service.AuthService;
import vn.edu.fpt.savora.service.UserActivityTrackingService;
import vn.edu.fpt.savora.exception.AppException;

@Controller
@RequiredArgsConstructor
public class AuthPageController {
    private final AuthService authService;
    private final UserActivityTrackingService userActivityTrackingService;

    @ModelAttribute("hideChatbot")
    public boolean hideChatbot() {
        return true;
    }

    @GetMapping("/login")
    public String loginPage(HttpSession session, Model model) {
        String existingRedirect = resolveAuthenticatedRedirect(session);
        if (existingRedirect != null) {
            return "redirect:" + existingRedirect;
        }
        if (!model.containsAttribute("loginForm")) model.addAttribute("loginForm", new LoginRequest());
        return "public/auth/login";
    }
    @PostMapping("/login")
    public String login(@Valid @ModelAttribute("loginForm") LoginRequest form,
                        BindingResult errors, Model model, HttpSession session, HttpServletRequest req) {
        String existingRedirect = resolveAuthenticatedRedirect(session);
        if (existingRedirect != null) {
            return "redirect:" + existingRedirect;
        }
        if (errors.hasErrors()) return "public/auth/login";
        try {
            AuthUserResponse authUser = authService.login(form);
            storeUser(session, authUser);
            userActivityTrackingService.recordUserLogin(authUser, req);
            return "redirect:" + (authUser.getRedirectUrl() != null ? authUser.getRedirectUrl() : "/home");
        } catch (AppException | IllegalArgumentException e) {
            model.addAttribute("errorMessage", e.getMessage());
            return "public/auth/login";
        }
    }
    @GetMapping("/register")
    public String registerPage(HttpSession session, Model model) {
        String existingRedirect = resolveAuthenticatedRedirect(session);
        if (existingRedirect != null) {
            return "redirect:" + existingRedirect;
        }
        if (!model.containsAttribute("registerForm")) model.addAttribute("registerForm", new RegisterRequest());
        return "public/auth/register";
    }
    @PostMapping("/register")
    public String register(@Valid @ModelAttribute("registerForm") RegisterRequest form,
                           BindingResult errors, Model model, HttpSession session) {
        String existingRedirect = resolveAuthenticatedRedirect(session);
        if (existingRedirect != null) {
            return "redirect:" + existingRedirect;
        }
        if (errors.hasErrors()) return "public/auth/register";
        try {
            storeUser(session, authService.register(form));
            return "redirect:/home";
        } catch (AppException | IllegalArgumentException e) {
            model.addAttribute("errorMessage", e.getMessage());
            return "public/auth/register";
        }
    }

    @GetMapping("/forgot-password")
    public String forgotPasswordPage(HttpSession session) {
        String existingRedirect = resolveAuthenticatedRedirect(session);
        if (existingRedirect != null) {
            return "redirect:" + existingRedirect;
        }
        return "public/auth/forgot-password";
    }

    private String resolveAuthenticatedRedirect(HttpSession session) {
        if (session == null || session.getAttribute("userId") == null) {
            return null;
        }
        Object roleIdObj = session.getAttribute("roleId");
        Integer roleId = (roleIdObj instanceof Number num) ? num.intValue() : null;
        String roleName = session.getAttribute("roleName") != null
                ? String.valueOf(session.getAttribute("roleName"))
                : null;
        if (Integer.valueOf(1).equals(roleId) || "ADMIN".equalsIgnoreCase(roleName)) {
            return "/admin/dashboard";
        }
        if (Integer.valueOf(3).equals(roleId) || "STAFF".equalsIgnoreCase(roleName)) {
            return "/staff/tables";
        }
        if (Integer.valueOf(4).equals(roleId) || "CHEF".equalsIgnoreCase(roleName)) {
            return "/staff/kitchen";
        }
        return "/home";
    }
    private void storeUser(HttpSession session, AuthUserResponse user) {
        session.setAttribute("userId", user.getUserId());
        session.setAttribute("roleId", user.getRoleId());
        session.setAttribute("roleName", user.getRoleName());
        session.setAttribute("fullName", user.getFullName());
        session.setAttribute("authUser", user);
    }
}
