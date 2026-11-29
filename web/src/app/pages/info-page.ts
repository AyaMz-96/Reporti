import { Component, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { FeedbackApi } from '../feedback-api';
import { TranslatePipe } from '../language';
import { readError } from '../report-api';

type InfoPageKind = 'contact' | 'about';

@Component({
  selector: 'app-info-page',
  imports: [ReactiveFormsModule, RouterLink, TranslatePipe],
  templateUrl: './info-page.html',
  styleUrl: './info-page.css',
})
export class InfoPage {
  private readonly route = inject(ActivatedRoute);
  private readonly feedbackApi = inject(FeedbackApi);
  private readonly formBuilder = inject(NonNullableFormBuilder);

  readonly page = this.route.snapshot.data['page'] as InfoPageKind;
  protected readonly feedbackForm = this.formBuilder.group({
    name: ['', [Validators.maxLength(120)]],
    email: ['', [Validators.email, Validators.maxLength(254)]],
    message: ['', [Validators.required, Validators.maxLength(5000), Validators.pattern(/\S/)]],
  });
  protected readonly feedbackSubmitting = signal(false);
  protected readonly feedbackSent = signal(false);
  protected readonly feedbackError = signal<string | null>(null);

  protected sendFeedback(): void {
    if (this.feedbackForm.invalid) {
      this.feedbackForm.markAllAsTouched();
      return;
    }

    const feedback = this.feedbackForm.getRawValue();
    this.feedbackSubmitting.set(true);
    this.feedbackError.set(null);
    this.feedbackApi.submit({
      name: feedback.name.trim() || null,
      email: feedback.email.trim() || null,
      message: feedback.message.trim(),
    }).subscribe({
      next: () => {
        this.feedbackSent.set(true);
        this.feedbackForm.reset();
        this.feedbackSubmitting.set(false);
      },
      error: (error) => {
        this.feedbackError.set(readError(error));
        this.feedbackSubmitting.set(false);
      },
    });
  }
}
