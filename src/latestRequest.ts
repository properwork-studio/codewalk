/*
 * 判斷一個非同步結果送達時是否已經過期。host 並行處理訊息,較早開始的尋找可能較晚
 * 完成,若照樣送出就會蓋掉讀者之後開啟的導讀或較新的列表。
 */

/** 只認最後一次請求:`begin()` 開始新的請求,同時讓先前的全部失效。 */
export class LatestRequest {
  private current = 0;

  /** @returns 查詢這次請求是否仍為最新;應在非同步工作完成後、送出結果前呼叫 */
  begin(): () => boolean {
    const id = ++this.current;
    return () => id === this.current;
  }

  /** 讓進行中的請求失效,但不開始新的。 */
  invalidate(): void {
    this.current++;
  }
}
