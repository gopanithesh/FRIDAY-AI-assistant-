package com.personal.assistant.di

import com.personal.assistant.action.alarm.ReminderAlarmManager
import com.personal.assistant.action.alarm.ReminderAlarmManagerImpl
import com.personal.assistant.action.apps.AppLauncherManager
import com.personal.assistant.action.apps.AppLauncherManagerImpl
import com.personal.assistant.action.calendar.CalendarManager
import com.personal.assistant.action.calendar.CalendarManagerImpl
import com.personal.assistant.action.call.PhoneCallManager
import com.personal.assistant.action.call.PhoneCallManagerImpl
import com.personal.assistant.action.contacts.ContactsResolver
import com.personal.assistant.action.contacts.ContactsResolverImpl
import com.personal.assistant.action.message.MessageManager
import com.personal.assistant.action.message.MessageManagerImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ActionModule {

    @Binds
    @Singleton
    abstract fun bindCalendarManager(
        impl: CalendarManagerImpl
    ): CalendarManager

    @Binds
    @Singleton
    abstract fun bindReminderAlarmManager(
        impl: ReminderAlarmManagerImpl
    ): ReminderAlarmManager

    @Binds
    @Singleton
    abstract fun bindContactsResolver(
        impl: ContactsResolverImpl
    ): ContactsResolver

    @Binds
    @Singleton
    abstract fun bindAppLauncherManager(
        impl: AppLauncherManagerImpl
    ): AppLauncherManager

    @Binds
    @Singleton
    abstract fun bindPhoneCallManager(
        impl: PhoneCallManagerImpl
    ): PhoneCallManager

    @Binds
    @Singleton
    abstract fun bindMessageManager(
        impl: MessageManagerImpl
    ): MessageManager
}
