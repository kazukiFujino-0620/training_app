package com.example.traning.coaching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.traning.dao.UserDao;
import com.example.traning.user.User;
import com.example.traning.user.service.UserService;
import java.security.Principal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

/** 機能見直し-1-#17: 指導メモ・けがの記録のWeb画面の受け付け（見られる人の判定はサービス側のテストで検証）。 */
@ExtendWith(MockitoExtension.class)
class CoachingControllerTest {

  @Mock private CoachingNoteService coachingNoteService;
  @Mock private InjuryRecordService injuryRecordService;
  @Mock private UserService userService;
  @Mock private UserDao userDao;
  @InjectMocks private CoachingController controller;

  private final Principal principal = () -> "u@example.com";
  private final User trainer = User.builder().userId(100).role("ROLE_TRAINER").build();
  private final User member = User.builder().userId(1).userName("佐藤 花子").role("ROLE_USER").build();

  @Test
  void メモを書いたら会員詳細の指導メモに戻る() {
    when(userService.getUserByEmail("u@example.com")).thenReturn(trainer);
    RedirectAttributesModelMap attrs = new RedirectAttributesModelMap();

    String view = controller.createMemo(1L, "スクワットのフォームを確認", principal, attrs);

    assertThat(view).isEqualTo("redirect:/admin/user/training-detail/1#notes-card");
    verify(coachingNoteService).createMemo(eq(trainer), eq(1L), eq("スクワットのフォームを確認"), any());
    assertThat(attrs.getFlashAttributes().get("notesSuccessMessage")).isEqualTo("メモを保存しました。");
  }

  @Test
  void 入力の誤りは会員詳細にエラーを出す() {
    when(userService.getUserByEmail("u@example.com")).thenReturn(trainer);
    doThrow(new IllegalArgumentException("内容を入力してください"))
        .when(coachingNoteService)
        .saveHandover(any(), any(), any(), any());
    RedirectAttributesModelMap attrs = new RedirectAttributesModelMap();

    controller.saveHandover(1L, " ", principal, attrs);

    assertThat(attrs.getFlashAttributes().get("notesErrorMessage")).isEqualTo("内容を入力してください");
  }

  @Test
  void 担当外の会員のメモの変更は403をそのまま返す() {
    when(userService.getUserByEmail("u@example.com")).thenReturn(trainer);
    doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
        .when(coachingNoteService)
        .deleteMemo(any(), any(), any(), any());

    assertThatThrownBy(
            () -> controller.deleteMemo(5L, 1L, principal, new RedirectAttributesModelMap()))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void けがの記録の入力画面は見られない会員なら403() {
    when(userService.getUserByEmail("u@example.com")).thenReturn(trainer);
    when(userDao.selectById(1)).thenReturn(member);
    when(injuryRecordService.canAccess(trainer, member)).thenReturn(false);

    assertThatThrownBy(() -> controller.newInjury(1L, principal, new ExtendedModelMap()))
        .isInstanceOf(ResponseStatusException.class);
  }

  @Test
  void けがの記録の入力の誤りは入力画面に戻し内容を残す() {
    when(userService.getUserByEmail("u@example.com")).thenReturn(trainer);
    when(userDao.selectById(1)).thenReturn(member);
    when(injuryRecordService.canAccess(trainer, member)).thenReturn(true);
    InjuryForm form = new InjuryForm();
    form.setBodyPart("右肩");
    doThrow(new IllegalArgumentException("日付を入力してください"))
        .when(injuryRecordService)
        .create(any(), any(), any(), any(), any());
    Model model = new ExtendedModelMap();

    String view =
        controller.createInjury(1L, form, principal, model, new RedirectAttributesModelMap());

    assertThat(view).isEqualTo("trainer/injury_form");
    assertThat(model.getAttribute("errorMessage")).isEqualTo("日付を入力してください");
    assertThat(model.getAttribute("form")).isSameAs(form);
  }

  @Test
  void けがの記録を修正したら会員詳細のけがの記録に戻る() {
    when(userService.getUserByEmail("u@example.com")).thenReturn(trainer);
    InjuryForm form = new InjuryForm();
    RedirectAttributesModelMap attrs = new RedirectAttributesModelMap();

    String view = controller.updateInjury(7L, 1L, form, principal, new ExtendedModelMap(), attrs);

    assertThat(view).isEqualTo("redirect:/admin/user/training-detail/1#injury-card");
    verify(injuryRecordService).update(eq(trainer), eq(1L), eq(7L), eq(form), any(), any());
  }

  @Test
  void けがの記録の編集画面は今の内容と変更の履歴を出す() {
    when(userService.getUserByEmail("u@example.com")).thenReturn(trainer);
    when(userDao.selectById(1)).thenReturn(member);
    when(injuryRecordService.canAccess(trainer, member)).thenReturn(true);
    InjuryForm form = new InjuryForm();
    when(injuryRecordService.formFor(trainer, 1L, 7L)).thenReturn(form);
    when(injuryRecordService.revisions(eq(trainer), eq(1L), eq(7L), any()))
        .thenReturn(List.of(new InjuryRecordService.RevisionView("11/10 山本 記録", "内容")));
    Model model = new ExtendedModelMap();

    String view = controller.editInjury(7L, 1L, principal, model);

    assertThat(view).isEqualTo("trainer/injury_form");
    assertThat(model.getAttribute("recordId")).isEqualTo(7L);
    assertThat(model.getAttribute("form")).isSameAs(form);
    assertThat((List<?>) model.getAttribute("revisions")).hasSize(1);
  }
}
