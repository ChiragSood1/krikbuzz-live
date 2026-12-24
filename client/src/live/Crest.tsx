export function Crest({ team }: { team: string }) {
  const falcon = team === 'PUN'
  return <svg className="crest" viewBox="0 0 112 116" aria-hidden="true">
    <path fill="#07111d" stroke={falcon ? '#ffb63b' : '#51dfff'} strokeWidth="3"
      d="M56 5 99 20l-4 46Q92 89 56 109 20 89 17 66l-4-46Z" />
    <path fill={falcon ? '#6c3011' : '#163781'} d="m56 11 37 13-4 42Q86 86 56 102 26 85 23 65l-4-41Z"/>
    <path fill={falcon ? '#ae4517' : '#205cc0'} d="m56 11 37 13-4 42Q86 86 56 102Z"/>
    {falcon ? <>
      <path fill="#151820" stroke="#111824" strokeWidth="6" d="m9 26 60 9 16 15 16 6-9 16-15-7-22 29-9-21-22-19 8-4Z"/>
      <path fill="#ffb52d" d="m4 23 64 13 15 14-25-4-20 1L20 39l34 2-37-7ZM17 46l41 6-27 6Zm16 16 21-3-8 12ZM59 58l21 1-13 8-12 22-5-13Z"/>
      <path fill="#fff5cb" d="m23 29 45 7 15 14-24-5-20-1 21-4ZM57 49l19 4-9 4Z"/>
      <path fill="#ffb52d" d="m80 53 20 4-9 13 1-7-17-4Z"/>
    </> : <>
      <path fill="#62e2ff" d="M9 96 46 41 40 61ZM18 100l37-38 14 1ZM26 104l47-36-8 14Z"/>
      <path fill="#0c1b42" stroke="#101c37" strokeWidth="6" d="m42 30 21 7 25-19-6 27 20 13-27 3-14 24-6-24-25-2 21-13Z"/>
      <path fill="#ecffff" d="m42 30 21 7 25-19-6 27 20 13-27 3-14 24-6-24-25-2 21-13Z"/>
      <path fill="#5ae6fc" d="m30 59 39-10 19-31-6 27 20 13-33-9-8 36-6-24Z"/>
      <path fill="#cbfaff" d="m36 18 2 7 7 2-7 2-2 7-2-7-7-2 7-2Z"/>
    </>}
  </svg>
}
