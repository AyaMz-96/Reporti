import { Routes } from '@angular/router';
import { AgentTasksPage } from './pages/agent-tasks-page';
import { roleGuard } from './auth/role-guard';

import { Home } from './pages/home';
import { InfoPage } from './pages/info-page';
import { ReportForm } from './report-form';
import { ReportList } from './report-list';
import { MapPage } from './pages/map-page';

import { authGuard } from './auth/auth-guard';
import { adminGuard } from './auth/role-guard';
import { LoginPage } from './pages/login-page';
import { RegisterPage } from './pages/register-page';
import { ForgotPasswordPage } from './pages/forgot-password-page';
import { ResetPasswordPage } from './pages/reset-password-page';
import { AccountPage } from './pages/account-page';
import { UsersPage } from './pages/users-page';
import { DashboardPage } from './pages/dashboard-page';
import { CategoriesPage } from './pages/categories-page';
import { AgentsPage } from './pages/agents-page';
import { ReportAssignmentPage } from './pages/report-assignment-page';
import { AdminFeedbackPage } from './pages/admin-feedback-page';
import { ManageDisputesPage } from './pages/manage-disputes-page';

export const routes: Routes = [
  { path: '', component: Home, title: 'Reporti' },
  { path: 'report', component: ReportForm, title: 'Submit a report' },
  { path: 'reports', component: ReportList, title: 'Reports' },
  { path: 'map', component: MapPage, title: 'Reports map' },

  { path: 'login', component: LoginPage },
  { path: 'register', component: RegisterPage },
  { path: 'forgot-password', component: ForgotPasswordPage },
  { path: 'reset-password', component: ResetPasswordPage },
  { path: 'account', component: AccountPage, canActivate: [authGuard] },

  { path: 'dashboard', component: DashboardPage, title: 'Dashboard', canActivate: [adminGuard] },
  { path: 'admin/users', component: UsersPage, title: 'Users', canActivate: [adminGuard] },
  { path: 'admin/agents', component: AgentsPage, title: 'Agents', canActivate: [adminGuard] },
  { path: 'admin/categories', component: CategoriesPage, title: 'Categories', canActivate: [adminGuard] },
  { path: 'admin/feedback', component: AdminFeedbackPage, title: 'Contact feedback', canActivate: [adminGuard] },
  { path: 'agent/assignments', component: ReportAssignmentPage, title: 'Assignments', canActivate: [authGuard] },
  { path: 'manager/disputes', component: ManageDisputesPage, title: 'Manage Disputes', canActivate: [roleGuard('sector_manager')] },
  { path: 'agent/tasks', component: AgentTasksPage, title: 'My work', canActivate: [roleGuard('agent', 'sector_manager')] },

  {
    path: 'contact',
    component: InfoPage,
    title: 'Contact',
    data: { page: 'contact' },
  },
  {
    path: 'about',
    component: InfoPage,
    title: 'About Reporti',
    data: { page: 'about' },
  },

  { path: '**', redirectTo: '', pathMatch: 'full' }, // doit toujours rester la DERNIÈRE route
];
