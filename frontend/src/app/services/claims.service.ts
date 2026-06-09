import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, Subject } from 'rxjs';
import { Client } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import { Claim, ClaimEvent, ClaimRequest, ClaimStatus } from '../models/claim.model';
import { environment } from '../../environments/environment';

@Injectable({ providedIn: 'root' })
export class ClaimsService {
  private readonly apiUrl = `${environment.apiUrl}/api/claims`;
  private stompClient: Client | null = null;
  private claimUpdates$ = new Subject<ClaimEvent>();

  constructor(private http: HttpClient) {}

  getClaims(status?: ClaimStatus): Observable<Claim[]> {
    const params = status ? { status } : {};
    return this.http.get<Claim[]>(this.apiUrl, { params });
  }

  getClaimById(id: number): Observable<Claim> {
    return this.http.get<Claim>(`${this.apiUrl}/${id}`);
  }

  submitClaim(request: ClaimRequest): Observable<Claim> {
    return this.http.post<Claim>(this.apiUrl, request);
  }

  updateStatus(id: number, status: ClaimStatus): Observable<Claim> {
    return this.http.patch<Claim>(`${this.apiUrl}/${id}/status`, { status });
  }

  connectWebSocket(): void {
    const socket = new SockJS(`${environment.apiUrl}/ws`);
    this.stompClient = new Client({
      webSocketFactory: () => socket,
      onConnect: () => {
        this.stompClient!.subscribe('/topic/claims', (message) => {
          const event: ClaimEvent = JSON.parse(message.body);
          this.claimUpdates$.next(event);
        });
      },
    });
    this.stompClient.activate();
  }

  subscribeToClaimUpdates(claimId: number): Observable<ClaimEvent> {
    const updates$ = new Subject<ClaimEvent>();
    if (this.stompClient?.connected) {
      this.stompClient.subscribe(`/topic/claims/${claimId}`, (message) => {
        updates$.next(JSON.parse(message.body));
      });
    }
    return updates$.asObservable();
  }

  getClaimUpdates(): Observable<ClaimEvent> {
    return this.claimUpdates$.asObservable();
  }

  disconnectWebSocket(): void {
    this.stompClient?.deactivate();
  }
}
