package ru.dreamjournal.telegram;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageReplyMarkup;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import ru.dreamjournal.user.TelegramProfile;
import ru.dreamjournal.user.UserRegistrationService;

public class TelegramUpdateHandler {

    private static final Logger log = LoggerFactory.getLogger(TelegramUpdateHandler.class);

    private static final String WELCOME = """
            Привет! Я помогу вести дневник сна 🌙

            /diary — запись в дневник.
            /calendar — календарь дневника.
            /stats — статистика месяца.
            /settings — напоминания, недельный итог и часовой пояс.

            /help — доступные команды.
            """;
    private static final String HELP = """
            Дневник сна 🌙

            /start — подключиться к дневнику
            /diary — запись в дневник
            /calendar — календарь, просмотр и заполнение прошлых дней
            /stats — статистика месяца
            /settings — напоминания, недельный итог и часовой пояс
            /cancel — отменить ввод настроек напоминаний
            /help — показать справку

            После последнего ответа запись сохранится автоматически. Изменить её можно кнопкой «Изменить».
            Включить напоминания и выбрать время — /settings.
            """;

    private final TelegramClient client;
    private final UserRegistrationService registrationService;
    private final String botUsername;
    private final SurveyTelegramController surveyController;
    private final ReminderSettingsController settingsController;

    public TelegramUpdateHandler(TelegramClient client, UserRegistrationService registrationService,
                                 TelegramBotProperties properties, SurveyTelegramController surveyController,
                                 ReminderSettingsController settingsController) {
        this.client = client;
        this.registrationService = registrationService;
        this.botUsername = properties.username();
        this.surveyController = surveyController;
        this.settingsController = settingsController;
    }

    public void handle(Update update) {
        if (update.hasCallbackQuery()) {
            var query = update.getCallbackQuery();
            if (query.getFrom() != null && !query.getFrom().getIsBot()
                    && query.getMessage() instanceof Message message && message.getChat() != null
                    && "private".equals(message.getChat().getType())
                    && query.getFrom().getId().equals(message.getChatId())) {
                String data = query.getData();
                // Older summaries have ordinary navigation callbacks and an obsolete settings button.
                if (message.hasText() && message.getText().startsWith("📊 Недельный итог\n")) {
                    removeWeeklySettingsButton(message);
                    if ("r:open".equals(data)) {
                        try {
                            client.execute(AnswerCallbackQuery.builder().callbackQueryId(query.getId())
                                    .text("Настройки доступны через /settings.").build());
                        } catch (TelegramApiException exception) {
                            log.warn("Weekly summary callback acknowledgement failed ({})", exception.getClass().getSimpleName());
                        }
                        return;
                    }
                    if (data != null && (data.startsWith("c:") || data.startsWith("t:"))) {
                        data = "w" + data;
                    }
                }
                if (data != null && data.startsWith("r:")) {
                    settingsController.callback(query.getFrom().getId(), message.getChatId(), message.getMessageId(),
                            query.getId(), data);
                } else {
                    settingsController.cancelInput(query.getFrom().getId());
                    surveyController.callback(query.getFrom().getId(), message.getChatId(), message.getMessageId(),
                            query.getId(), data);
                }
            }
            return;
        }
        if (!update.hasMessage()) {
            return;
        }
        Message message = update.getMessage();
        if (message.getChat() == null || !"private".equals(message.getChat().getType())
                || message.getFrom() == null || message.getFrom().getIsBot()
                || !message.hasText()) {
            return;
        }

        String command = message.getText().strip().split("\\s+", 2)[0];
        if (!command.startsWith("/")) {
            if (!settingsController.text(message.getFrom().getId(), message.getChatId(), message.getText())) {
                surveyController.text(message.getFrom().getId(), message.getChatId(), message.getText());
            }
            return;
        }
        int mentionIndex = command.indexOf('@');
        if (mentionIndex >= 0) {
            if (!command.substring(mentionIndex + 1).equalsIgnoreCase(botUsername)) {
                return;
            }
            command = command.substring(0, mentionIndex);
        }

        boolean cancelledSettingsInput = settingsController.cancelInput(message.getFrom().getId());
        switch (command) {
            case "/start" -> start(message);
            case "/diary" -> {
                if (register(message)) {
                    surveyController.open(message.getFrom().getId(), message.getChatId());
                }
            }
            case "/cancel" -> {
                if (cancelledSettingsInput) {
                    settingsController.open(message.getFrom().getId(), message.getChatId());
                } else {
                    reply(message.getChatId(), "Сейчас нет ввода настроек для отмены. Запись в дневник — /diary.");
                }
            }
            case "/settings" -> {
                if (register(message)) {
                    settingsController.open(message.getFrom().getId(), message.getChatId());
                }
            }
            case "/calendar" -> {
                if (register(message)) {
                    surveyController.calendar(message.getFrom().getId(), message.getChatId());
                }
            }
            case "/stats" -> {
                if (register(message)) {
                    surveyController.statistics(message.getFrom().getId(), message.getChatId());
                }
            }
            case "/help" -> reply(message.getChatId(), HELP);
            default -> reply(message.getChatId(), "Доступные команды — /help. Начать знакомство — /start.");
        }
    }

    private void start(Message message) {
        if (register(message)) {
            reply(message.getChatId(), WELCOME);
        }
    }

    private boolean register(Message message) {
        var from = message.getFrom();
        try {
            registrationService.register(new TelegramProfile(from.getId(), message.getChatId(),
                    from.getUserName(), from.getFirstName(), from.getLastName()));
        } catch (DataAccessException exception) {
            log.error("User registration failed ({})", exception.getClass().getSimpleName());
            reply(message.getChatId(), "Не удалось сохранить профиль. Попробуй отправить /start ещё раз.");
            return false;
        }
        return true;
    }

    private void reply(long chatId, String text) {
        try {
            client.execute(SendMessage.builder().chatId(chatId).text(text).build());
        } catch (TelegramApiException exception) {
            // Exceptions from HTTP clients can contain a URL with the bot token.
            log.warn("Telegram message delivery failed ({})", exception.getClass().getSimpleName());
        }
    }

    private void removeWeeklySettingsButton(Message message) {
        var keyboard = message.getReplyMarkup();
        if (keyboard == null || keyboard.getKeyboard().stream().flatMap(java.util.Collection::stream)
                .noneMatch(button -> "r:open".equals(button.getCallbackData()))) {
            return;
        }
        var rows = keyboard.getKeyboard().stream()
                .map(row -> new InlineKeyboardRow(row.stream().filter(button -> !"r:open".equals(button.getCallbackData())).toList()))
                .filter(row -> !row.isEmpty()).toList();
        try {
            client.execute(EditMessageReplyMarkup.builder().chatId(message.getChatId()).messageId(message.getMessageId())
                    .replyMarkup(InlineKeyboardMarkup.builder().keyboard(rows).build()).build());
        } catch (TelegramApiException exception) {
            log.warn("Weekly summary keyboard update failed ({})", exception.getClass().getSimpleName());
        }
    }
}
