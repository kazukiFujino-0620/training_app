package com.example.traning.organization;

import com.example.traning.audit.AuditLog;
import com.example.traning.user.Role;
import com.example.traning.user.User;
import com.example.traning.user.service.UserService;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * ジムの設定画面（機能見直し-1-#15 仮画面D）。ジム管理者（自分のジム）とシステム管理者（全ジム）のみ。
 *
 * <p>「店舗管理者・ジム管理者が会員の健康に関わる情報を見られるか」（初期値: 見られない）と、けがの記録（機能見直し-1-#17、 初期値:
 * 使わない。法務の確認済みのジムだけ「使う」にでき、使う店舗を選ぶ）。法務の確認はシステム管理者だけが変える。
 */
@Controller
@RequestMapping("/admin/gym-settings")
@PreAuthorize("hasAnyRole('ADMIN', 'ORG_ADMIN')")
public class AdminGymSettingController {

  private final GymSettingService gymSettingService;
  private final UserService userService;

  public AdminGymSettingController(GymSettingService gymSettingService, UserService userService) {
    this.gymSettingService = gymSettingService;
    this.userService = userService;
  }

  private User currentUser() {
    Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    String email = (principal instanceof UserDetails ud) ? ud.getUsername() : "";
    return userService.getUserByEmail(email);
  }

  /**
   * @param gymId システム管理者がジムを選ぶ場合のみ（ジム管理者は自分のジムに固定）
   */
  @GetMapping
  public String show(@RequestParam(required = false) Long gymId, Model model) {
    User actor = currentUser();
    List<Organization> gyms = gymSettingService.listEditableGyms(actor);
    Organization selected =
        gyms.stream()
            .filter(g -> gymId == null || g.getId().equals(gymId))
            .findFirst()
            .orElse(gyms.isEmpty() ? null : gyms.get(0));
    model.addAttribute("gyms", gyms);
    model.addAttribute("selectedGym", selected);
    model.addAttribute(
        "setting", selected != null ? gymSettingService.getForGym(selected.getId()) : null);
    model.addAttribute(
        "stores", selected != null ? gymSettingService.storesOf(selected.getId()) : List.of());
    model.addAttribute(
        "injuryLogStoreIds",
        selected != null ? gymSettingService.selectedInjuryLogStoreIds(selected.getId()) : null);
    model.addAttribute("injuryLogLockedMessage", GymSettingService.INJURY_LOG_LOCKED_MESSAGE);
    model.addAttribute("isSystemAdmin", Role.fromValue(actor.getRole()) == Role.ADMIN);
    return "admin/gym_settings";
  }

  @AuditLog(action = "ADMIN_GYM_SETTING_UPDATE", targetTable = "gym_settings")
  @PostMapping
  public String update(
      @RequestParam Long gymId,
      @RequestParam boolean staffHealthInfoVisible,
      @RequestParam(required = false) Boolean injuryLogEnabled,
      @RequestParam(required = false) List<Long> injuryLogStoreIds,
      RedirectAttributes redirectAttributes) {
    try {
      gymSettingService.updateSettings(
          currentUser(), gymId, staffHealthInfoVisible, injuryLogEnabled, injuryLogStoreIds);
      redirectAttributes.addFlashAttribute("successMessage", "ジムの設定を保存しました。");
    } catch (IllegalArgumentException e) {
      redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
    }
    return "redirect:/admin/gym-settings?gymId=" + gymId;
  }

  /** けがの記録の法務の確認（機能見直し-1-#17）。システム管理者だけ。変更は監査ログに残す。 */
  @AuditLog(action = "ADMIN_GYM_INJURY_LOG_LEGAL_CONFIRM", targetTable = "gym_settings")
  @PostMapping("/injury-log-legal")
  @PreAuthorize("hasRole('ADMIN')")
  public String updateInjuryLogLegal(
      @RequestParam Long gymId,
      @RequestParam(defaultValue = "false") boolean confirmed,
      RedirectAttributes redirectAttributes) {
    gymSettingService.updateInjuryLogLegalConfirmed(
        currentUser(), gymId, confirmed, LocalDateTime.now());
    redirectAttributes.addFlashAttribute(
        "successMessage",
        confirmed ? "法務の確認済みにしました。けがの記録を使えるようになりました。" : "法務の確認を外しました。けがの記録は使わない扱いになります。");
    return "redirect:/admin/gym-settings?gymId=" + gymId;
  }
}
