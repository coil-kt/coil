![Coil](logo.svg)

مكتبة لتحميل الصور لـ [Android](https://www.android.com/) و[Compose Multiplatform](https://www.jetbrains.com/lp/compose-multiplatform/). تتميز Coil بأنها:

- **سريعة**: تُجري Coil عددًا من التحسينات، منها التخزين المؤقت (caching) في الذاكرة وعلى القرص، وتصغير أبعاد الصورة (downsampling)، وإيقاف الطلبات مؤقتًا أو إلغاؤها تلقائيًا، وغير ذلك.
- **خفيفة**: لا تعتمد Coil إلا على Kotlin وCoroutines وOkio، وتعمل بسلاسة مع أداة تصغير الكود R8 من Google.
- **سهلة الاستخدام**: تستفيد واجهة برمجة التطبيقات (API) في Coil من ميزات لغة Kotlin لتحقيق البساطة وتقليل الكود المتكرر (boilerplate) إلى أدنى حد.
- **حديثة**: صُممت Coil لـ Kotlin أولًا (Kotlin-first)، وتتكامل مع المكتبات الحديثة، ومنها Compose وCoroutines وOkio وOkHttp وKtor.

اسم Coil اختصار لعبارة: **Co**routine **I**mage **L**oader.

## البدء السريع

استورد مكتبة Compose و[مكتبة شبكات](https://coil-kt.github.io/coil/network/) (networking library):

```kotlin
implementation("io.coil-kt.coil3:coil-compose:3.7.0")
implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")
```

لتحميل صورة، استخدم الدالة القابلة للتركيب (composable) `AsyncImage`:

```kotlin
AsyncImage(
    model = "https://example.com/image.jpg",
    contentDescription = null,
)
```

اطّلع على [التوثيق الكامل لـ Coil من هنا](https://coil-kt.github.io/coil/getting_started/).

## الترخيص

    Copyright 2026 Coil Contributors

    Licensed under the Apache License, Version 2.0 (the "License");
    you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

       https://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing, software
    distributed under the License is distributed on an "AS IS" BASIS,
    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
    See the License for the specific language governing permissions and
    limitations under the License.
