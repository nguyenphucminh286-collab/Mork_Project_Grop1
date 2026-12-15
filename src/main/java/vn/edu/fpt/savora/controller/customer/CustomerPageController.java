package vn.edu.fpt.savora.controller.customer;

import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.service.ReservationService;
import vn.edu.fpt.savora.service.WalletService;

@Controller
@RequiredArgsConstructor
public class CustomerPageController {

    private final ReservationService reservationService;
    private final UserRepository userRepository;
    private final WalletService walletService;

    @GetMapping("/customer/reservations")
    public String myReservationsPage(HttpSession session, Model model) {
        Integer userId = session != null ? (Integer) session.getAttribute("userId") : null;
        if (userId == null) {
            return "redirect:/login";
        }
        model.addAttribute("reservations", reservationService.getCustomerReservations(userId));
        model.addAttribute("walletBalance", walletService.getCustomerBalance(userId));
        return "customer/reservation/my-reservations";
    }

    @GetMapping("/customer/wallet")
    public String myWalletPage(HttpSession session, Model model) {
        Integer userId = session != null ? (Integer) session.getAttribute("userId") : null;
        if (userId == null) {
            return "redirect:/login";
        }
        User user = userRepository.findById(userId).orElse(null);
        model.addAttribute("walletUser", user);
        model.addAttribute("walletOverview", walletService.getCustomerWalletOverview(userId));
        return "customer/wallet/my-wallet";
    }

    @GetMapping("/customer/profile")
    public String customerProfilePage(HttpSession session, Model model) {
        Integer userId = session != null ? (Integer) session.getAttribute("userId") : null;
        if (userId == null) {
            return "redirect:/login";
        }
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            return "redirect:/login";
        }
        model.addAttribute("customerUser", user);
        model.addAttribute("walletBalance", walletService.getCustomerBalance(userId));
        return "customer/account/profile";
    }
}
