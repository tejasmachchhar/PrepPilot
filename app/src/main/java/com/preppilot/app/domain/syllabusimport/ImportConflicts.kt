package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.domain.ProjectSnapshot

/**
 * Builds the field-level conflict list shown in the review panel.
 *
 * Only matched records can conflict; a brand-new record has nothing stored to
 * keep. Conflicts are computed from the same [FieldMergePolicy] the commit
 * engine uses, so the default radio choice and the written result cannot drift.
 */
object ImportConflicts {

    fun compute(
        document: SyllabusImportDocument,
        plan: MatchPlan,
        snapshot: ProjectSnapshot,
    ): List<ImportConflict> {
        val conflicts = mutableListOf<ImportConflict>()

        fun add(
            recordType: String,
            importedKey: String,
            label: String,
            field: String,
            current: Any?,
            incoming: Any?,
            userEditedFields: String?,
            origin: String?,
        ) {
            if (incoming == null) return
            val incomingText = incoming.toString()
            if (incomingText.isBlank()) return
            if (current?.toString() == incomingText) return

            conflicts += ImportConflict(
                recordType = recordType,
                importedKey = importedKey,
                recordLabel = label,
                fieldName = field,
                currentValue = current?.toString(),
                incomingValue = incomingText,
                defaultChoice = FieldMergePolicy.defaultChoice(
                    current = current,
                    incoming = incoming,
                    userEditedFields = userEditedFields,
                    field = field,
                    origin = origin,
                ),
                userEdited = UserEditTracker.contains(userEditedFields, field),
            )
        }

        document.stages.forEach { stage ->
            stage.sections.forEach { section ->
                val subject = snapshot.subjects.firstOrNull {
                    it.id == plan.subjectIds[section.sectionId]
                }
                if (subject != null) {
                    add(
                        ImportRecordTypes.SUBJECT,
                        section.sectionId,
                        subject.name,
                        UserEditTracker.NAME,
                        subject.name,
                        section.sectionName,
                        subject.userEditedFields,
                        subject.origin,
                    )
                    add(
                        ImportRecordTypes.SUBJECT,
                        section.sectionId,
                        subject.name,
                        UserEditTracker.PRIORITY,
                        subject.priority,
                        section.priority,
                        subject.userEditedFields,
                        subject.origin,
                    )
                }

                section.topics.forEach { topic ->
                    val existing = snapshot.topics.firstOrNull { it.id == plan.topicIds[topic.topicId] }
                        ?: return@forEach
                    val label = existing.name
                    val userEdited = existing.userEditedFields
                    val origin = existing.origin
                    add(
                        ImportRecordTypes.TOPIC, topic.topicId, label, UserEditTracker.NAME,
                        existing.name, topic.topicName, userEdited, origin,
                    )
                    add(
                        ImportRecordTypes.TOPIC, topic.topicId, label, UserEditTracker.PRIORITY,
                        existing.priority, topic.priority, userEdited, origin,
                    )
                    add(
                        ImportRecordTypes.TOPIC, topic.topicId, label, UserEditTracker.DIFFICULTY,
                        existing.difficulty, topic.difficulty, userEdited, origin,
                    )
                    add(
                        ImportRecordTypes.TOPIC, topic.topicId, label, UserEditTracker.TARGET_QUESTION_COUNT,
                        existing.targetQuestionCount,
                        topic.questionCount?.likely ?: topic.questionCount?.max ?: topic.questionCount?.min,
                        userEdited, origin,
                    )
                    add(
                        ImportRecordTypes.TOPIC, topic.topicId, label, UserEditTracker.TARGET_MARKS,
                        existing.targetMarks,
                        topic.marks?.likely ?: topic.marks?.max ?: topic.marks?.min,
                        userEdited, origin,
                    )
                    add(
                        ImportRecordTypes.TOPIC, topic.topicId, label, UserEditTracker.WEIGHTAGE_PERCENT,
                        existing.weightagePercent, topic.weightagePercent, userEdited, origin,
                    )
                    add(
                        ImportRecordTypes.TOPIC, topic.topicId, label, UserEditTracker.WEIGHTAGE_BASIS,
                        existing.weightageBasis, topic.weightageBasis, userEdited, origin,
                    )
                    add(
                        ImportRecordTypes.TOPIC, topic.topicId, label, UserEditTracker.ESTIMATED_HOURS,
                        existing.estimatedHours, topic.estimatedHours, userEdited, origin,
                    )
                    add(
                        ImportRecordTypes.TOPIC, topic.topicId, label, UserEditTracker.TARGET_COMPLETION_DATE,
                        existing.targetCompletionDate, topic.targetCompletionDate, userEdited, origin,
                    )
                }
            }
        }

        document.resources.forEach { resource ->
            val existing = snapshot.resources.firstOrNull { it.id == plan.resourceIds[resource.resourceId] }
                ?: return@forEach
            val label = existing.title
            val userEdited = existing.userEditedFields
            val origin = existing.origin
            add(
                ImportRecordTypes.RESOURCE, resource.resourceId, label, UserEditTracker.NAME,
                existing.title, resource.title, userEdited, origin,
            )
            add(
                ImportRecordTypes.RESOURCE, resource.resourceId, label, UserEditTracker.URL,
                existing.url, resource.url, userEdited, origin,
            )
            add(
                ImportRecordTypes.RESOURCE, resource.resourceId, label, UserEditTracker.AUTHOR,
                existing.author, resource.author, userEdited, origin,
            )
            add(
                ImportRecordTypes.RESOURCE, resource.resourceId, label, UserEditTracker.TOTAL_UNITS,
                existing.totalUnits, resource.totalUnits, userEdited, origin,
            )
            add(
                ImportRecordTypes.RESOURCE, resource.resourceId, label, UserEditTracker.ESTIMATED_STUDY_MINUTES,
                existing.estimatedStudyMinutes, resource.estimatedStudyMinutes, userEdited, origin,
            )
        }

        return conflicts.sortedWith(
            compareBy({ it.recordType }, { it.importedKey }, { it.fieldName }),
        )
    }
}
