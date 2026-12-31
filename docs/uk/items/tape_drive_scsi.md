---
description: "Стример: записує резервні копії сервера на касету."
guides: [novak]
with: [tape_cassette, server_tower, card_scsi]
---
Стає у відсік {% include i.html id="server_tower" text="серверної вежі" %}, потрібна {% include i.html id="card_scsi" text="карта SCSI" %}.

1. Клацни стример {% include i.html id="tape_cassette" text="касетою" %}, щоб вставити. Порожньою рукою виймеш.
2. На сервері Novak: `backup sys`. Сервер працює далі, `tape` показує, скільки зроблено.
3. Повернути файли: `restore sys`, або лише один: `restore sys:public\a.txt`.

- Чим це краще за [дзеркало](../novak.html#дзеркало-щоб-нічого-не-зникло): касету можна сховати в іншому місці, і видалені файли на ній лишаються.
- Працює лише із сервером Novak, у DOS для нього програми немає.
