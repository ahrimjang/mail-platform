/* 가입 유입 경로 — 공개 페이지에 ?ref=… 가 붙어 들어오면 가입할 때까지만 브라우저에 들고 있다가
   가입 요청에 실어 보낸다. 탭을 닫으면 사라지는 sessionStorage 를 쓰고, 가입이 끝나면 바로 지운다.
   개인을 식별하는 값이 아니다(어느 글·페이지에서 왔는지의 이름). 형식은 서버와 같게: 영문·숫자·-_ 32자 이내. */
const KEY = "signup.ref";
const REF = /^[A-Za-z0-9_-]{1,32}$/;

/** 주소의 ref 값을 보관한다. 형식에 안 맞으면 버린다. 렌더 중이 아니라 effect 에서 부를 것. */
export function captureSignupRef(search: string): void {
  try {
    const ref = new URLSearchParams(search).get("ref");
    if (ref && REF.test(ref)) sessionStorage.setItem(KEY, ref);
  } catch {
    /* 저장소를 못 쓰는 환경이면 경로 없이 가입된다 */
  }
}

export function pendingSignupRef(): string | null {
  try {
    return sessionStorage.getItem(KEY);
  } catch {
    return null;
  }
}

export function clearSignupRef(): void {
  try {
    sessionStorage.removeItem(KEY);
  } catch {
    /* 무시 */
  }
}
