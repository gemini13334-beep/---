using System;
using OneMore.Core;
using UnityEngine;

namespace OneMore.UnityPort
{
    public sealed partial class OneMoreGame
    {
        private bool profileTransferOpen;
        private bool awaitingDocument;

        private void ShowProfileTransfer(string feedback = "")
        {
            NewPage(true);
            profileTransferOpen = true;
            Header("СОХРАНЕНИЯ");
            Label(feedback, 145, 95, 22);
            awaitingDocument = AndroidProfileDocuments.IsPending();
            if (awaitingDocument)
                return;
            Button("ИМПОРТИРОВАТЬ ПРОФИЛЬ", 264, () => OpenProfileDocument(false));
            Button("ЭКСПОРТИРОВАТЬ ПРОФИЛЬ", 346, () => OpenProfileDocument(true));
            if (Profile.TryReadBeforeImport(profilePath, catalog, out Profile previous))
                Button("ВОССТАНОВИТЬ ПРОШЛЫЙ ПРОФИЛЬ", 428, () => PreviewProfile(previous));
            Button("НАЗАД", 528, ShowSettings);
        }

        private void OpenProfileDocument(bool export)
        {
            byte[] document = export ? profile.ExportDocument() : null;
            if (document != null && document.Length > Profile.MaxDocumentBytes)
            {
                ShowProfileTransfer("ПРОФИЛЬ СЛИШКОМ ВЕЛИК ДЛЯ ЭКСПОРТА");
                return;
            }
            if (!AndroidProfileDocuments.Open(document))
            {
                ShowProfileTransfer("НЕ УДАЛОСЬ ОТКРЫТЬ ВЫБОР ФАЙЛА");
                return;
            }
            ShowProfileTransfer("ОЖИДАНИЕ ФАЙЛА");
        }

        private void PollProfileTransfer()
        {
            if (!profileTransferOpen || !awaitingDocument)
                return;
            string[] reply = AndroidProfileDocuments.TakeResult();
            if (reply == null)
                return;
            awaitingDocument = false;
            switch (reply[0])
            {
                case "import":
                    try
                    {
                        if (Profile.TryReadDocument(Convert.FromBase64String(reply[1]), catalog, out Profile incoming))
                        {
                            PreviewProfile(incoming);
                            return;
                        }
                    }
                    catch (FormatException) { }
                    ShowProfileTransfer("ФАЙЛ НЕ УДАЛОСЬ ПРОЧИТАТЬ КАК ПРОФИЛЬ ONE MORE");
                    break;
                case "export":
                    ShowProfileTransfer("КОПИЯ ПРОФИЛЯ СОХРАНЕНА");
                    break;
                case "cancelled":
                    ShowProfileTransfer();
                    break;
                case "too-large":
                    ShowProfileTransfer("ДОПУСТИМЫЙ РАЗМЕР ФАЙЛА — ДО 64 КБ");
                    break;
                default:
                    ShowProfileTransfer("НЕ УДАЛОСЬ ПОЛУЧИТЬ ДОСТУП К ФАЙЛУ");
                    break;
            }
        }

        private void PreviewProfile(Profile incoming)
        {
            NewPage(true);
            Header("ЗАМЕНА ПРОФИЛЯ");
            Label("ТЕКУЩИЙ ПРОФИЛЬ\n" + ProfileSummary(profile), 155, 110, 22);
            Label("ВЫБРАННЫЙ ПРОФИЛЬ\n" + ProfileSummary(incoming), 280, 110, 22);
            Label("Перед заменой игра сохранит предыдущий профиль", 410, 62, 18);
            Button("ЗАМЕНИТЬ ПРОФИЛЬ", 505, () =>
            {
                if (!incoming.TryInstall(profilePath, catalog, profile))
                {
                    ShowProfileTransfer("НЕ УДАЛОСЬ ЗАМЕНИТЬ ПРОФИЛЬ");
                    return;
                }
                profile = incoming;
                lastResult = "ПРОФИЛЬ ЗАГРУЖЕН";
                ShowMenu();
            }, true);
            Button("ОТМЕНА", 587, () => ShowProfileTransfer());
        }

        private string ProfileSummary(Profile value) =>
            catalog.heroes[value.Selected].name + "  ·  УР. " + value.HunterLevel +
            "\nКРЕДИТЫ " + value.Credits + "  ·  РЕКОРД " + value.Best;
    }
}
