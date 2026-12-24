package bg.evolution.ritam.core

/** What the voice says in the bioenergetic exercises, in one language. */
interface PosePhrases {
    /** The name of the pose as a sentence: "Лък." */
    fun name(pose: Pose): String
    /** How to get into [pose], one sentence at a time; [again] for the second side of the same pose. */
    fun steps(pose: Pose, side: Side?): List<String>
    /** How to leave [pose] before the next one. */
    fun leave(pose: Pose): String
    val turnOver: String
    val otherLeg: String
    /** As the hold begins: "Остани така. Една минута." */
    fun hold(pose: Pose, ms: Long): String
    /** Said now and then during the hold. */
    fun reminders(pose: Pose): List<String>
    /** In the middle of the hold. */
    fun half(pose: Pose): String
    val tenLeft: String
    /** After the last pose. */
    val rest: String
    val feel: String
    fun finished(activeMs: Long, complete: Boolean): String
}

/** Every sentence here is recorded in full (tools/voice/units.py), so none has more than twelve words. */
object BgPosePhrases : PosePhrases {
    private const val BREATHE = "Дишай дълбоко, с корема."
    private const val SOUND = "Издишай със звук, ако ти се иска."
    private const val TREMBLE = "Ако краката затреперят, остави ги."
    private const val JAW = "Отпусни челюстта."

    override fun name(pose: Pose) = when (pose) {
        Pose.STANCE -> "Основна стойка."
        Pose.SHAKE -> "Разтърсване."
        Pose.HIPS -> "Кръгове с таза."
        Pose.ONE_LEG -> "На един крак."
        Pose.BOW -> "Лък."
        Pose.BEND -> "Наклон напред."
        Pose.KICK -> "Ритане."
        Pose.LEGS_UP -> "Крака нагоре."
    }

    override fun steps(pose: Pose, side: Side?) = when (pose) {
        Pose.STANCE -> listOf(
            "Стъпалата са успоредни, на една педя едно от друго.", "Свий леко коленете.",
            "Разпредели тежестта по цялото стъпало.", "Отпусни корема и раменете.",
        )
        Pose.SHAKE -> listOf("Отпусни коленете.", "Стъпалата остават на пода.", "Пружинирай леко и остави тялото да се тресе.")
        Pose.HIPS -> listOf(
            "Разкрачи се на ширината на раменете.", "Сложи ръце на кръста и свий леко коленете.", "Ще въртиш таза бавно, в широк кръг.",
        )
        Pose.ONE_LEG -> if (side == Side.RIGHT) listOf("Сега тежестта е на десния крак.")
        else listOf("Пренеси тежестта на левия крак и свий коляното.", "Десният крак само докосва пода.", "Ако трябва, хвани се за стол.")
        Pose.BOW -> listOf(
            "Разкрачи се на ширината на раменете.", "Стъпалата сочат леко навътре.", "Опри юмруци отзад в кръста.",
            "Свий коленете, но дръж петите на пода.", "Избутай таза напред и се извий назад.",
        )
        Pose.BEND -> listOf(
            "Събери стъпалата на една педя, леко навътре.", "Наведи се и отпусни главата надолу.",
            "Докосни пода с пръсти, без да се подпираш.", "Остави коленете леко свити.",
        )
        Pose.KICK -> listOf("Легни по гръб върху легло или дебел дюшек.", "Ще риташ с изпънати, отпуснати крака.")
        Pose.LEGS_UP -> listOf("Легни по гръб.", "Вдигни краката и насочи петите към тавана.", "Коленете са леко свити, а кръстът е на пода.")
    }

    override fun leave(pose: Pose) = when (pose) {
        Pose.STANCE, Pose.SHAKE, Pose.HIPS, Pose.ONE_LEG -> "Отпусни се."
        Pose.BOW -> "Бавно се изправи."
        Pose.BEND -> "Бавно се изправи, прешлен по прешлен."
        Pose.KICK -> "Отпусни краката."
        Pose.LEGS_UP -> "Бавно свали краката."
    }

    override val turnOver = "Обърни се настрани и стани бавно."
    override val otherLeg = "Смени крака."

    override fun hold(pose: Pose, ms: Long) = (if (pose.moving) "Започни. " else "Остани така. ") + BgPhrases.duration(ms).capitalizeFirst() + "."

    override fun reminders(pose: Pose) = when (pose) {
        Pose.STANCE -> listOf("Усети пода под краката си.", BREATHE, JAW, TREMBLE)
        Pose.SHAKE -> listOf("Отпусни ръцете и раменете.", SOUND, JAW, "Нека цялото тяло се тресе.")
        Pose.HIPS -> listOf(BREATHE, "Раменете остават почти неподвижни.", JAW)
        Pose.ONE_LEG -> listOf(BREATHE, TREMBLE, "Усети цялото стъпало.")
        Pose.BOW -> listOf(BREATHE, TREMBLE, "Петите остават на пода.", JAW, SOUND)
        Pose.BEND -> listOf("Отпусни врата.", BREATHE, TREMBLE, "Бавно изправяй коленете, но не докрай.", SOUND)
        Pose.KICK -> listOf("Ритай с целия крак.", "С всеки ритник можеш да казваш „не“.", "Не спирай да дишаш.")
        Pose.LEGS_UP -> listOf(BREATHE, TREMBLE, "Насочи петите нагоре.", JAW)
    }

    override fun half(pose: Pose) = if (pose == Pose.HIPS) "Смени посоката." else "Половината!"
    override val tenLeft = "Още десет секунди."
    override val rest = "Полежи малко и усети как дишаш."
    override val feel = "Постой така и усети краката си."

    override fun finished(activeMs: Long, complete: Boolean) =
        (if (complete) "Браво! " else "") + "Упражненията приключиха. Общо време: " + BgPhrases.duration(activeMs) + "."
}

object EnPosePhrases : PosePhrases {
    private const val BREATHE = "Breathe deeply, into your belly."
    private const val SOUND = "Let out a sound as you breathe out, if you like."
    private const val TREMBLE = "If your legs start to tremble, let them."
    private const val JAW = "Relax your jaw."

    override fun name(pose: Pose) = when (pose) {
        Pose.STANCE -> "Basic stance."
        Pose.SHAKE -> "Shaking loose."
        Pose.HIPS -> "Hip circles."
        Pose.ONE_LEG -> "On one leg."
        Pose.BOW -> "The bow."
        Pose.BEND -> "Forward bend."
        Pose.KICK -> "Kicking."
        Pose.LEGS_UP -> "Legs up."
    }

    override fun steps(pose: Pose, side: Side?) = when (pose) {
        Pose.STANCE -> listOf(
            "Stand with your feet parallel, a hand’s width apart.", "Bend your knees slightly.",
            "Spread your weight over the whole foot.", "Relax your belly and shoulders.",
        )
        Pose.SHAKE -> listOf("Loosen your knees.", "Keep your feet on the floor.", "Bounce gently and let your body shake.")
        Pose.HIPS -> listOf(
            "Stand with your feet shoulder-width apart.", "Put your hands on your waist and bend your knees slightly.", "You will turn your hips slowly, in a wide circle.",
        )
        Pose.ONE_LEG -> if (side == Side.RIGHT) listOf("Now your weight is on the right leg.")
        else listOf("Shift your weight to the left leg and bend the knee.", "The right foot only touches the floor.", "Hold on to a chair if you need to.")
        Pose.BOW -> listOf(
            "Stand with your feet shoulder-width apart.", "Turn your toes slightly inward.", "Press your fists into the small of your back.",
            "Bend your knees, but keep your heels down.", "Push your hips forward and arch back.",
        )
        Pose.BEND -> listOf(
            "Bring your feet a hand’s width apart, toes slightly inward.", "Bend forward and let your head hang.",
            "Touch the floor with your fingers, without leaning on them.", "Keep your knees slightly bent.",
        )
        Pose.KICK -> listOf("Lie on your back on a bed or a thick mattress.", "You will kick with long, loose legs.")
        Pose.LEGS_UP -> listOf("Lie on your back.", "Raise your legs, with your heels towards the ceiling.", "Knees slightly bent, lower back on the floor.")
    }

    override fun leave(pose: Pose) = when (pose) {
        Pose.STANCE, Pose.SHAKE, Pose.HIPS, Pose.ONE_LEG -> "Let go."
        Pose.BOW -> "Slowly come up straight."
        Pose.BEND -> "Slowly come up, one vertebra at a time."
        Pose.KICK -> "Rest your legs."
        Pose.LEGS_UP -> "Slowly lower your legs."
    }

    override val turnOver = "Turn on your side and get up slowly."
    override val otherLeg = "Change legs."

    override fun hold(pose: Pose, ms: Long) = (if (pose.moving) "Begin. " else "Stay like this. ") + EnPhrases.duration(ms).capitalizeFirst() + "."

    override fun reminders(pose: Pose) = when (pose) {
        Pose.STANCE -> listOf("Feel the floor under your feet.", BREATHE, JAW, TREMBLE)
        Pose.SHAKE -> listOf("Loosen your arms and shoulders.", SOUND, JAW, "Let your whole body shake.")
        Pose.HIPS -> listOf(BREATHE, "Your shoulders hardly move.", JAW)
        Pose.ONE_LEG -> listOf(BREATHE, TREMBLE, "Feel your whole foot.")
        Pose.BOW -> listOf(BREATHE, TREMBLE, "Keep your heels on the floor.", JAW, SOUND)
        Pose.BEND -> listOf("Relax your neck.", BREATHE, TREMBLE, "Slowly straighten your knees, but not all the way.", SOUND)
        Pose.KICK -> listOf("Kick with the whole leg.", "You can say “no” with every kick.", "Keep breathing.")
        Pose.LEGS_UP -> listOf(BREATHE, TREMBLE, "Push your heels up.", JAW)
    }

    override fun half(pose: Pose) = if (pose == Pose.HIPS) "Change direction." else "Halfway!"
    override val tenLeft = "Ten more seconds."
    override val rest = "Lie still for a while and feel your breath."
    override val feel = "Stand like this and feel your legs."

    override fun finished(activeMs: Long, complete: Boolean) =
        (if (complete) "Well done! " else "") + "Exercises complete. Total time: " + EnPhrases.duration(activeMs) + "."
}

/** The pose sentences in the app's current language. */
val PoseTalk: PosePhrases get() = if (isEnglish) EnPosePhrases else BgPosePhrases
