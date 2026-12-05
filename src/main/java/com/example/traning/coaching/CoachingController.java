package com.example.traning.coaching;

import com.example.traning.audit.AuditLog;
import com.example.traning.common.WebErrorCode;
import com.example.traning.dao.UserDao;
import com.example.traning.user.User;
import com.example.traning.user.service.UserService;
import java.security.Principal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 指導メモとけがの記録（機能見直し-1-#17）のWeb画面の受け付け。スタッフ（トレーナー・店舗管理者・ジム管理者・システム管理者）だけ。
 *
 * <p>見られる・書けるかは {@link CoachingNoteService}・{@link
 * InjuryRecordService}で判定する（担当外・範囲外・けがの記録を使わない店舗は403）。
 * 指導メモの表示は会員詳細（/admin/user/training-detail/{id}）のカード。けがの記録の入力・修正は専用の画面。
 *
 * <p>監査ログの対象IDは、記録の変更・削除では記録のID、新規作成では会員のID。
 */
@Controller
@RequestMapping("/trainer/members/{memberId}")
@PreAuthorize("hasAnyRole('ADMIN', 'ORG_ADMIN', 'STORE_ADMIN', 'TRAINER')")
public class CoachingController {

  private final CoachingNoteService coachingNoteService;
  private final InjuryRecordService injuryRecordService;
  private final UserService userService;
  private final UserDao userDao;

  public CoachingController(
      CoachingNoteService coachingNoteService,
      InjuryRecordService injuryRecordService,
      UserService userService,
      UserDao userDao) {
    this.coachingNoteService = coachingNoteService;
    this.injuryRecordService = injuryRecordService;
    this.userService = userService;
    this.userDao = userDao;
  }

  // ===================== 指導メモ =====================

  @AuditLog(action = "COACHING_NOTE_CREATE", targetTable = "coaching_notes")
  @PostMapping("/notes")
  public String createMemo(
      @PathVariable Long memberId,
      @RequestParam(required = false) String body,
      Principal principal,
      RedirectAttributes redirectAttributes) {
    User viewer = viewer(principal);
    try {
      coachingNoteService.createMemo(viewer, memberId, body, LocalDateTime.now());
      redirectAttributes.addFlashAttribute("notesSuccessMessage", "メモを保存しました。");
    } catch (IllegalArgumentException e) {
      notesError(redirectAttributes, e);
    }
    return backToNotes(memberId);
  }

  @AuditLog(action = "COACHING_NOTE_HANDOVER_SAVE", targetTable = "coaching_notes")
  @PostMapping("/notes/handover")
  public String saveHandover(
      @PathVariable Long memberId,
      @RequestParam(required = false) String body,
      Principal principal,
      RedirectAttributes redirectAttributes) {
    User viewer = viewer(principal);
    try {
      coachingNoteService.saveHandover(viewer, memberId, body, LocalDateTime.now());
      redirectAttributes.addFlashAttribute("notesSuccessMessage", "引き継ぎの注意点を保存しました。");
    } catch (IllegalArgumentException e) {
      notesError(redirectAttributes, e);
    }
    return backToNotes(memberId);
  }

  @AuditLog(action = "COACHING_NOTE_UPDATE", targetTable = "coaching_notes")
  @PostMapping("/notes/{noteId}")
  public String updateMemo(
      @PathVariable Long noteId,
      @PathVariable Long memberId,
      @RequestParam(required = false) String body,
      Principal principal,
      RedirectAttributes redirectAttributes) {
    User viewer = viewer(principal);
    try {
      coachingNoteService.updateMemo(viewer, memberId, noteId, body, LocalDateTime.now());
      redirectAttributes.addFlashAttribute("notesSuccessMessage", "メモを保存しました。");
    } catch (IllegalArgumentException e) {
      notesError(redirectAttributes, e);
    }
    return backToNotes(memberId);
  }

  @AuditLog(action = "COACHING_NOTE_DELETE", targetTable = "coaching_notes")
  @PostMapping("/notes/{noteId}/delete")
  public String deleteMemo(
      @PathVariable Long noteId,
      @PathVariable Long memberId,
      Principal principal,
      RedirectAttributes redirectAttributes) {
    coachingNoteService.deleteMemo(viewer(principal), memberId, noteId, LocalDateTime.now());
    redirectAttributes.addFlashAttribute("notesSuccessMessage", "メモを削除しました。変更の履歴には残ります。");
    return backToNotes(memberId);
  }

  // ===================== けがの記録 =====================

  @GetMapping("/injuries/new")
  public String newInjury(@PathVariable Long memberId, Principal principal, Model model) {
    User member = requireInjuryAccess(viewer(principal), memberId);
    InjuryForm form = new InjuryForm();
    form.setInjuryDate(LocalDate.now());
    return injuryForm(model, member, form, null);
  }

  @AuditLog(action = "INJURY_RECORD_CREATE", targetTable = "injury_records")
  @PostMapping("/injuries")
  public String createInjury(
      @PathVariable Long memberId,
      @ModelAttribute InjuryForm form,
      Principal principal,
      Model model,
      RedirectAttributes redirectAttributes) {
    User viewer = viewer(principal);
    try {
      injuryRecordService.create(viewer, memberId, form, LocalDate.now(), LocalDateTime.now());
    } catch (IllegalArgumentException e) {
      model.addAttribute("errorMessage", e.getMessage());
      model.addAttribute("errorCode", WebErrorCode.VALIDATION_ERROR);
      return injuryForm(model, requireInjuryAccess(viewer, memberId), form, null);
    }
    redirectAttributes.addFlashAttribute("injurySuccessMessage", "けがの記録を保存しました。");
    return backToInjuries(memberId);
  }

  @GetMapping("/injuries/{recordId}/edit")
  public String editInjury(
      @PathVariable Long recordId, @PathVariable Long memberId, Principal principal, Model model) {
    User viewer = viewer(principal);
    User member = requireInjuryAccess(viewer, memberId);
    InjuryForm form = injuryRecordService.formFor(viewer, memberId, recordId);
    model.addAttribute(
        "revisions", injuryRecordService.revisions(viewer, memberId, recordId, LocalDate.now()));
    return injuryForm(model, member, form, recordId);
  }

  @AuditLog(action = "INJURY_RECORD_UPDATE", targetTable = "injury_records")
  @PostMapping("/injuries/{recordId}")
  public String updateInjury(
      @PathVariable Long recordId,
      @PathVariable Long memberId,
      @ModelAttribute InjuryForm form,
      Principal principal,
      Model model,
      RedirectAttributes redirectAttributes) {
    User viewer = viewer(principal);
    try {
      injuryRecordService.update(
          viewer, memberId, recordId, form, LocalDate.now(), LocalDateTime.now());
    } catch (IllegalArgumentException e) {
      model.addAttribute("errorMessage", e.getMessage());
      model.addAttribute("errorCode", WebErrorCode.VALIDATION_ERROR);
      model.addAttribute(
          "revisions", injuryRecordService.revisions(viewer, memberId, recordId, LocalDate.now()));
      return injuryForm(model, requireInjuryAccess(viewer, memberId), form, recordId);
    }
    redirectAttributes.addFlashAttribute("injurySuccessMessage", "けがの記録を保存しました。");
    return backToInjuries(memberId);
  }

  @AuditLog(action = "INJURY_RECORD_DELETE", targetTable = "injury_records")
  @PostMapping("/injuries/{recordId}/delete")
  public String deleteInjury(
      @PathVariable Long recordId,
      @PathVariable Long memberId,
      Principal principal,
      RedirectAttributes redirectAttributes) {
    injuryRecordService.delete(viewer(principal), memberId, recordId, LocalDateTime.now());
    redirectAttributes.addFlashAttribute("injurySuccessMessage", "けがの記録を削除しました。変更の履歴には残ります。");
    return backToInjuries(memberId);
  }

  // ===================== 内部 =====================

  private User viewer(Principal principal) {
    return userService.getUserByEmail(principal.getName());
  }

  private User requireInjuryAccess(User viewer, Long memberId) {
    User member = userDao.selectById(memberId.intValue());
    if (!injuryRecordService.canAccess(viewer, member)) {
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "この会員のけがの記録を見る権限がありません");
    }
    return member;
  }

  private static String injuryForm(Model model, User member, InjuryForm form, Long recordId) {
    model.addAttribute("member", member);
    model.addAttribute("form", form);
    model.addAttribute("recordId", recordId);
    model.addAttribute("bodyPartMax", InjuryRecordService.BODY_PART_MAX_LENGTH);
    model.addAttribute("situationMax", InjuryRecordService.SITUATION_MAX_LENGTH);
    model.addAttribute("responseMax", InjuryRecordService.RESPONSE_MAX_LENGTH);
    return "trainer/injury_form";
  }

  private static void notesError(
      RedirectAttributes redirectAttributes, IllegalArgumentException e) {
    redirectAttributes.addFlashAttribute("notesErrorMessage", e.getMessage());
    redirectAttributes.addFlashAttribute("errorCode", WebErrorCode.VALIDATION_ERROR);
  }

  private static String backToNotes(Long memberId) {
    return "redirect:/admin/user/training-detail/" + memberId + "#notes-card";
  }

  private static String backToInjuries(Long memberId) {
    return "redirect:/admin/user/training-detail/" + memberId + "#injury-card";
  }
}
