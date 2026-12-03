package vn.edu.fpt.savora.controller.customer;

import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import vn.edu.fpt.savora.dto.response.QrTableSessionResponse;
import vn.edu.fpt.savora.service.QrOrderService;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Controller
@RequiredArgsConstructor
public class QrOrderPageController {

    private final QrOrderService qrOrderService;

    @GetMapping("/qr/table/{tableCode}")
    public String qrTablePage(
            @PathVariable String tableCode,
            @RequestParam(name = "token", required = false) String qrToken,
            HttpSession session,
            Model model
    ) {
        String staffRedirect = resolveStaffTokenRedirect(tableCode, qrToken, session);
        if (staffRedirect != null) {
            return staffRedirect;
        }
        populateTableModel(tableCode, qrToken, model);
        return "public/qr/qr-order";
    }

    @GetMapping("/qr/order")
    public String qrOrderPage(
            @RequestParam(name = "table", defaultValue = "T1-B01") String tableCode,
            @RequestParam(name = "token", required = false) String qrToken,
            HttpSession session,
            Model model
    ) {
        String staffRedirect = resolveStaffTokenRedirect(tableCode, qrToken, session);
        if (staffRedirect != null) {
            return staffRedirect;
        }
        populateTableModel(tableCode, qrToken, model);
        return "public/qr/qr-order";
    }

    private String resolveStaffTokenRedirect(String tableCode, String qrToken, HttpSession session) {
        if ((qrToken != null && !qrToken.isBlank()) || session == null) {
            return null;
        }
        String role = session.getAttribute("roleName") != null
                ? String.valueOf(session.getAttribute("roleName")).trim().toUpperCase()
                : "";
        if (!"ADMIN".equals(role) && !"STAFF".equals(role)) {
            return null;
        }
        QrTableSessionResponse tableSession = qrOrderService.getTableSession(tableCode);
        if (tableSession.getQrToken() == null || tableSession.getQrToken().isBlank()) {
            return null;
        }
        String encodedCode = URLEncoder.encode(tableSession.getTableCode(), StandardCharsets.UTF_8);
        String encodedToken = URLEncoder.encode(tableSession.getQrToken(), StandardCharsets.UTF_8);
        return "redirect:/qr/table/" + encodedCode + "?token=" + encodedToken;
    }

    private void populateTableModel(String tableCode, String qrToken, Model model) {
        String code = tableCode != null ? tableCode.trim().toUpperCase() : "T1-B01";
        model.addAttribute("initialTableCode", code);
        model.addAttribute("initialQrToken", qrToken != null ? qrToken.trim() : "");
        try {
            QrTableSessionResponse session = qrOrderService.getPublicTableSession(code, qrToken);
            model.addAttribute("tableSession", session);
            model.addAttribute("initialTableCode", session.getTableCode());
        } catch (Exception ex) {
            model.addAttribute("qrAccessError", ex.getMessage());
        }
    }
}
